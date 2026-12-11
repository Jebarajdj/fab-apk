(function() {
  if (window.__FAB_ANDROID_GHOST_INIT__) return;
  window.__FAB_ANDROID_GHOST_INIT__ = true;

  const bridge = window.FabAndroidBridge;
  if (!bridge) return;

  const IGNORED_TAGS = new Set(['SCRIPT', 'STYLE', 'NOSCRIPT', 'TEMPLATE', 'HEAD', 'META', 'LINK', 'TITLE']);

  const wait = (ms) => new Promise(r => setTimeout(r, ms));

  function isElementVisible(el) {
    if (!el || el.nodeType !== 1) return false;
    const style = window.getComputedStyle(el);
    if (!style || style.display === 'none' || style.visibility === 'hidden' || style.opacity === '0') return false;
    const rect = el.getBoundingClientRect();
    return rect.width > 0 && rect.height > 0;
  }

  function deepTextCheck(phrases) {
    let found = false;
    const walk = (node) => {
      if (found || !node) return;
      if (node.nodeType === 1) {
        if (IGNORED_TAGS.has(node.tagName)) return;
        if (node !== document.body && node !== document.documentElement && !isElementVisible(node)) return;
        if (node.shadowRoot) walk(node.shadowRoot);
      } else if (node.nodeType === 3) {
        const parent = node.parentElement;
        if (!parent || IGNORED_TAGS.has(parent.tagName) || !isElementVisible(parent)) return;
        const t = (node.textContent || '').toLowerCase().replace(/\s+/g, ' ').trim();
        if (t.length > 0 && t.length <= 160 && phrases.some(p => t.includes(p))) {
          found = true;
          return;
        }
      }
      if (node.childNodes) {
        for (let i = 0; i < node.childNodes.length; i++) {
          walk(node.childNodes[i]);
          if (found) return;
        }
      }
    };
    walk(document.body || document.documentElement);
    return found;
  }

  function hasFreePriceText(text) {
    const t = (text || '').toLowerCase();
    return t.includes('free') || t.includes('-100%') || /(?:\$|₹|€|£)\s*0(?:\.00)?(?:\s|$|[^\d.])/.test(t);
  }

  function hasNonZeroPriceText(text) {
    const t = (text || '').toLowerCase().replace(/(?:\$|₹|€|£)\s*\d+[\d,.]*k\b/g, '');
    if (t.includes('free') || t.includes('-100%')) return false;
    if (/(?:\$|₹|€|£)\s*0(?:\.00)?(?:\s|$|[^\d.])/.test(t)) return false;
    return /(?:\$|₹|€|£)\s*[1-9][\d,.]*/.test(t) || /(?:\$|₹|€|£)\s*0\.[1-9]\d*/.test(t);
  }

  function hardClick(el) {
    if (!el) return;
    try { el.scrollIntoView({ behavior: 'instant', block: 'center' }); } catch (e) {}
    ['pointerdown', 'mousedown', 'pointerup', 'mouseup', 'click'].forEach(evt => {
      try { el.dispatchEvent(new MouseEvent(evt, { bubbles: true, cancelable: true, view: window })); } catch (e) {}
    });
    try { el.click(); } catch (e) {}
  }

  function isInNavOrCard(el) {
    return !!el.closest('header, nav, footer, a[href*="/listings/"], a[href*="/bundles/"]');
  }

  function findLicenseButton() {
    const byId = document.getElementById('license-select');
    if (byId && isElementVisible(byId)) return byId;
    const btns = Array.from(document.querySelectorAll('button, [role="combobox"], [role="button"]'));
    return btns.find(el => {
      if (!isElementVisible(el) || isInNavOrCard(el)) return false;
      const t = (el.innerText || el.textContent || '').toLowerCase().replace(/\s+/g, ' ').trim();
      if (!t || t.length > 140) return false;
      if (t.includes('select a license')) return true;
      return (t.includes('personal') || t.includes('professional')) && !t.includes('add to') && !t.includes('buy now');
    }) || null;
  }

  function isCheckoutOverlayOpen() {
    const iframes = Array.from(document.querySelectorAll('iframe'));
    for (const ifr of iframes) {
      if (!isElementVisible(ifr)) continue;
      const src = (ifr.getAttribute('src') || ifr.src || '').toLowerCase();
      if (src.includes('epicgames.com') || src.includes('checkout') || src.includes('payment')) return true;
    }
    return deepTextCheck(['this is free. add it to your library']);
  }

  function checkDomOwnership() {
    if (isCheckoutOverlayOpen()) return false;
    const licBtn = findLicenseButton();
    if (licBtn && (licBtn.innerText || '').toLowerCase().includes('select a license')) return false;

    const aside = document.querySelector('main aside, aside') || document.body;
    const hasPurchaseBtn = Array.from(aside.querySelectorAll('button, a, [role="button"]')).some(el => {
      if (!isElementVisible(el) || isInNavOrCard(el)) return false;
      const bt = (el.innerText || el.textContent || '').toLowerCase().replace(/\s+/g, ' ').trim();
      return bt === 'buy now' || bt === 'add to library' || bt === 'add to my library' || bt === 'checkout';
    });
    if (hasPurchaseBtn) return false;

    const phrases = ['saved in my library', 'view in my library', 'saved to library', 'you own this', 'already own'];
    return deepTextCheck(phrases);
  }

  // Mode 1: Scrape Limited-Time Free top 3 UUIDs
  if (window.location.href.includes('fab.com/limited-time-free')) {
    (async () => {
      for (let i = 0; i < 15; i++) {
        await wait(1200);
        const links = Array.from(document.querySelectorAll('a[href*="/listings/"], a[href*="/bundles/"]'));
        const found = [];
        for (const a of links) {
          const href = a.getAttribute('href') || '';
          const m = href.match(/\/(listings|bundles)\/([0-9a-f\-]{36})/i);
          if (m) {
            const entry = `${m[1].toLowerCase()}:${m[2].toLowerCase()}`;
            if (!found.includes(entry)) found.push(entry);
          }
          if (found.length >= 3) break;
        }
        if (found.length > 0) {
          bridge.onPromosScraped(JSON.stringify(found.slice(0, 3)));
          return;
        }
      }
      bridge.onPromosScraped('[]');
    })();
    return;
  }

  // Mode 2: Claim Listing or Bundle page
  if (window.location.href.includes('fab.com/listings/') || window.location.href.includes('fab.com/bundles/')) {
    let hasClickedBuy = false;
    let cloudflareSent = false;

    (async () => {
      await wait(2200);
      for (let attempt = 0; attempt < 25; attempt++) {
        if (deepTextCheck(['please complete a security check', 'verifying you are human', 'one more step'])) {
          if (!cloudflareSent) {
            cloudflareSent = true;
            bridge.onCloudflareSos();
          }
          await wait(2000);
          continue;
        } else if (cloudflareSent) {
          cloudflareSent = false;
          bridge.onCloudflareSolved();
        }

        if (checkDomOwnership()) {
          if (hasClickedBuy) bridge.onCheckoutComplete('dom_library');
          else bridge.onAlreadyOwned();
          return;
        }

        if (hasClickedBuy && deepTextCheck(["it's all yours", "added to your library", "order confirmed"])) {
          bridge.onCheckoutComplete('iframe_receipt');
          return;
        }

        // Click modal "Add to library" if visible
        const modalBtns = Array.from(document.querySelectorAll('button, [role="button"], a')).filter(el => {
          if (!isElementVisible(el) || el.disabled) return false;
          const t = (el.innerText || el.textContent || '').toLowerCase().replace(/\s+/g, ' ').trim();
          return t === 'add to library' || t === 'add to my library';
        });
        if (modalBtns.length > 0) {
          hasClickedBuy = true;
          bridge.onBuyClicked();
          hardClick(modalBtns[0]);
          await wait(2000);
          continue;
        }

        if (hasClickedBuy) {
          await wait(1500);
          continue;
        }

        // Select free license if needed
        const licBtn = findLicenseButton();
        if (licBtn) {
          const lt = (licBtn.innerText || '').toLowerCase();
          if (lt.includes('select a license') || hasNonZeroPriceText(lt)) {
            if (licBtn.getAttribute('aria-expanded') !== 'true') {
              hardClick(licBtn);
              await wait(1800);
            }
            const opts = Array.from(document.querySelectorAll('[role="option"], [role="menuitemradio"], [role="radio"], li, label'));
            const freeOpt = opts.find(el => {
              if (!isElementVisible(el) || el === licBtn) return false;
              const txt = (el.innerText || el.textContent || '').toLowerCase();
              return txt.length < 250 && hasFreePriceText(txt) && !hasNonZeroPriceText(txt);
            });
            if (freeOpt) {
              hardClick(freeOpt);
              await wait(2200);
            } else {
              await wait(1500);
              continue;
            }
          }
        }

        // Click Buy now / Add to library
        const actionBtn = Array.from(document.querySelectorAll('button, a, [role="button"]')).find(el => {
          if (!isElementVisible(el) || isInNavOrCard(el) || el.disabled) return false;
          const t = (el.innerText || el.textContent || '').toLowerCase().replace(/\s+/g, ' ').trim();
          return t === 'add to my library' || t === 'add to library' || t === 'buy now' || t === 'get for free';
        });

        if (actionBtn) {
          hasClickedBuy = true;
          bridge.onBuyClicked();
          hardClick(actionBtn);
          await wait(2500);
        } else {
          await wait(1800);
        }
      }
      bridge.onCheckoutFailed('TIMEOUT');
    })();
  }
})();
