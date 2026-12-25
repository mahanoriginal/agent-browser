(function() {
    if (window.__agentBrowserRuntimeReady) return;
    window.__agentBrowserRuntimeReady = true;

    let nextElementId = 1;
    const idToElement = new WeakMap();
    const reverseMap = new Map();

    function isElementVisible(el) {
        if (!el || el.nodeType !== 1) return false;
        const style = window.getComputedStyle(el);
        if (!style) return false;
        if (style.display === 'none' || style.visibility === 'hidden' || parseFloat(style.opacity) === 0) {
            return false;
        }
        const rect = el.getBoundingClientRect();
        if (rect.width < 2 || rect.height < 2) return false;
        return true;
    }

    function getAccessibleLabel(el) {
        const ariaLabel = el.getAttribute('aria-label');
        if (ariaLabel && ariaLabel.trim()) return ariaLabel.trim();

        const labelledBy = el.getAttribute('aria-labelledby');
        if (labelledBy) {
            const parts = labelledBy.split(/\s+/).map(id => {
                const ref = document.getElementById(id);
                return ref ? (ref.innerText || ref.textContent || '').trim() : '';
            }).filter(Boolean);
            if (parts.length) return parts.join(' ');
        }

        if (el.id) {
            try {
                const assoc = document.querySelector('label[for="' + CSS.escape(el.id) + '"]');
                if (assoc && assoc.innerText && assoc.innerText.trim()) {
                    return assoc.innerText.trim();
                }
            } catch (e) {}
        }

        const parentLabel = el.closest('label');
        if (parentLabel) {
            const clone = parentLabel.cloneNode(true);
            clone.querySelectorAll('input,select,textarea,button').forEach(n => n.remove());
            const txt = (clone.textContent || '').trim();
            if (txt) return txt;
        }

        const placeholder = el.getAttribute('placeholder');
        if (placeholder && placeholder.trim()) return placeholder.trim();

        const title = el.getAttribute('title');
        if (title && title.trim()) return title.trim();

        const alt = el.getAttribute('alt');
        if (alt && alt.trim()) return alt.trim();

        const imgChild = el.querySelector && el.querySelector('img[alt]');
        if (imgChild && imgChild.getAttribute('alt')) {
            return imgChild.getAttribute('alt').trim();
        }

        return (el.innerText || el.textContent || el.value || '').replace(/\s+/g, ' ').trim();
    }

    function isInteractive(el) {
        if (!el || el.nodeType !== 1) return false;
        const tag = el.tagName.toLowerCase();
        if (tag === 'a' && (el.hasAttribute('href') || el.getAttribute('role') === 'button' || el.onclick)) return true;
        if (tag === 'button' || tag === 'input' || tag === 'textarea' || tag === 'select' || tag === 'summary') {
            if (tag === 'input' && (el.type || '').toLowerCase() === 'hidden') return false;
            return true;
        }
        if (el.isContentEditable) return true;
        const role = (el.getAttribute('role') || '').toLowerCase();
        if (['button', 'link', 'textbox', 'searchbox', 'combobox', 'listbox', 'option', 'checkbox', 'radio', 'switch', 'tab', 'menuitem', 'slider'].includes(role)) {
            return true;
        }
        if (el.hasAttribute('onclick') || el.getAttribute('tabindex') === '0') {
            return true;
        }
        try {
            const style = window.getComputedStyle(el);
            if (style.cursor === 'pointer' && el.children.length <= 3) {
                const text = (el.innerText || '').trim();
                if (text.length > 0 && text.length <= 120) return true;
            }
        } catch (e) {}
        return false;
    }

    function collectElements(root, out) {
        const walker = document.createTreeWalker(root, NodeFilter.SHOW_ELEMENT, null);
        let node = walker.currentNode;
        while (node) {
            if (node.nodeType === 1) {
                const tag = node.tagName.toLowerCase();
                if (tag !== 'script' && tag !== 'style' && tag !== 'noscript' && tag !== 'svg') {
                    if (isInteractive(node) && isElementVisible(node)) {
                        out.push(node);
                    }
                    if (node.shadowRoot) {
                        collectElements(node.shadowRoot, out);
                    }
                }
            }
            node = walker.nextNode();
        }
    }

    function extractVisibleText(maxChars) {
        const chunks = [];
        let totalLen = 0;
        const skipTags = new Set(['SCRIPT', 'STYLE', 'NOSCRIPT', 'TEMPLATE', 'SVG', 'HEAD']);

        function walk(node) {
            if (totalLen >= maxChars) return;
            if (!node) return;
            if (node.nodeType === Node.TEXT_NODE) {
                const t = (node.nodeValue || '').replace(/\s+/g, ' ').trim();
                if (t.length > 0) {
                    chunks.push(t);
                    totalLen += t.length + 1;
                }
                return;
            }
            if (node.nodeType !== Node.ELEMENT_NODE) return;
            if (skipTags.has(node.tagName)) return;
            if (node.id === '__agent_highlight_ring' || node.id === '__agent_highlight_pill') return;

            const style = window.getComputedStyle(node);
            if (style && (style.display === 'none' || style.visibility === 'hidden')) return;

            const isBlock = /^(H[1-6]|P|DIV|LI|TR|SECTION|ARTICLE|HEADER|FOOTER|MAIN|NAV|BLOCKQUOTE|DT|DD)$/.test(node.tagName);
            if (isBlock && chunks.length > 0 && chunks[chunks.length - 1] !== '\n') {
                chunks.push('\n');
                totalLen += 1;
            }

            if (node.shadowRoot) {
                for (const child of node.shadowRoot.childNodes) {
                    walk(child);
                    if (totalLen >= maxChars) break;
                }
            }
            for (const child of node.childNodes) {
                walk(child);
                if (totalLen >= maxChars) break;
            }
        }

        if (document.body) walk(document.body);
        return chunks.join(' ')
            .replace(/ *\n */g, '\n')
            .replace(/\n{3,}/g, '\n\n')
            .trim()
            .slice(0, maxChars);
    }

    function showHighlight(el, labelText) {
        window.__agentClearHighlight();
        if (!el) return;
        const rect = el.getBoundingClientRect();
        const ring = document.createElement('div');
        ring.id = '__agent_highlight_ring';
        ring.style.cssText = [
            'position:fixed',
            'left:' + Math.max(0, rect.left - 4) + 'px',
            'top:' + Math.max(0, rect.top - 4) + 'px',
            'width:' + Math.min(window.innerWidth, rect.width + 8) + 'px',
            'height:' + Math.min(window.innerHeight, rect.height + 8) + 'px',
            'border:2.5px solid #38BDF8',
            'border-radius:10px',
            'background:rgba(56,189,248,0.14)',
            'box-shadow:0 0 0 4px rgba(56,189,248,0.22), 0 4px 18px rgba(56,189,248,0.35)',
            'z-index:2147483646',
            'pointer-events:none',
            'transition:all 120ms ease-out'
        ].join(';');
        document.documentElement.appendChild(ring);

        if (labelText) {
            const pill = document.createElement('div');
            pill.id = '__agent_highlight_pill';
            const pillTop = rect.top > 36 ? (rect.top - 32) : Math.min(window.innerHeight - 32, rect.bottom + 8);
            const pillLeft = Math.max(8, Math.min(window.innerWidth - 200, rect.left));
            pill.textContent = labelText.slice(0, 42);
            pill.style.cssText = [
                'position:fixed',
                'left:' + pillLeft + 'px',
                'top:' + pillTop + 'px',
                'padding:4px 10px',
                'border-radius:999px',
                'background:#0F172A',
                'color:#E0F2FE',
                'border:1px solid #38BDF8',
                'font-family:system-ui,-apple-system,sans-serif',
                'font-size:12px',
                'font-weight:600',
                'line-height:1.2',
                'box-shadow:0 6px 18px rgba(0,0,0,0.45)',
                'z-index:2147483647',
                'pointer-events:none',
                'white-space:nowrap'
            ].join(';');
            document.documentElement.appendChild(pill);
        }
    }

    window.__agentClearHighlight = function() {
        const r = document.getElementById('__agent_highlight_ring');
        if (r) r.remove();
        const p = document.getElementById('__agent_highlight_pill');
        if (p) p.remove();
    };

    window.__agentObserve = function() {
        const vw = window.innerWidth || 360;
        const vh = window.innerHeight || 720;
        const found = [];
        if (document.body) {
            collectElements(document.body, found);
        }

        const elements = [];
        reverseMap.clear();

        const scored = found.map(el => {
            const rect = el.getBoundingClientRect();
            const inVp = rect.bottom >= 0 && rect.top <= vh && rect.right >= 0 && rect.left <= vw;
            return { el, rect, inVp };
        });

        scored.sort((a, b) => {
            if (a.inVp !== b.inVp) return a.inVp ? -1 : 1;
            return (a.rect.top - b.rect.top) || (a.rect.left - b.rect.left);
        });

        const MAX_ELEMENTS = 130;
        for (let i = 0; i < scored.length && elements.length < MAX_ELEMENTS; i++) {
            const { el, rect, inVp } = scored[i];
            let assignedId = idToElement.get(el);
            if (!assignedId) {
                assignedId = nextElementId++;
                idToElement.set(el, assignedId);
            }
            el.setAttribute('data-agent-id', String(assignedId));
            reverseMap.set(assignedId, el);

            const tag = el.tagName.toLowerCase();
            const role = el.getAttribute('role') || (tag === 'a' ? 'link' : tag === 'button' ? 'button' : tag);
            const type = (el.getAttribute('type') || '').toLowerCase();
            const label = getAccessibleLabel(el).slice(0, 90);
            let value = '';
            if (tag === 'input' || tag === 'textarea' || tag === 'select') {
                value = type === 'password' ? (el.value ? '••••' : '') : String(el.value || '').slice(0, 80);
            } else if (el.isContentEditable) {
                value = (el.innerText || '').trim().slice(0, 80);
            }

            let options = null;
            if (tag === 'select') {
                options = Array.from(el.options).slice(0, 25).map(o => ({
                    v: String(o.value || '').slice(0, 40),
                    t: String(o.text || '').trim().slice(0, 50)
                }));
            }

            const href = tag === 'a' ? (el.getAttribute('href') || '').slice(0, 100) : '';
            const checked = (type === 'checkbox' || type === 'radio')
                ? Boolean(el.checked)
                : (el.getAttribute('aria-checked') === 'true' ? true : (el.getAttribute('aria-checked') === 'false' ? false : null));

            elements.push({
                id: assignedId,
                tag: tag,
                role: role,
                type: type,
                label: label,
                value: value,
                checked: checked,
                disabled: Boolean(el.disabled || el.getAttribute('aria-disabled') === 'true'),
                href: href,
                options: options,
                rect: [
                    Math.round(rect.left),
                    Math.round(rect.top),
                    Math.round(rect.width),
                    Math.round(rect.height)
                ],
                inViewport: inVp
            });
        }

        const text = extractVisibleText(5200);

        let canvasArea = 0;
        document.querySelectorAll('canvas, svg').forEach(c => {
            const r = c.getBoundingClientRect();
            if (r.width > 80 && r.height > 80 && r.top < vh && r.bottom > 0) {
                canvasArea += r.width * r.height;
            }
        });
        let imgArea = 0;
        document.querySelectorAll('img, video').forEach(im => {
            const r = im.getBoundingClientRect();
            if (r.width > 60 && r.height > 60 && r.top < vh && r.bottom > 0) {
                imgArea += r.width * r.height;
            }
        });
        const vpArea = Math.max(1, vw * vh);
        const imageAreaRatio = Number(((canvasArea + imgArea) / vpArea).toFixed(2));
        const isCanvasHeavy = (canvasArea / vpArea) > 0.25 || imageAreaRatio > 0.55;
        const isSparseDom = elements.length < 4 && text.length < 250;

        return JSON.stringify({
            url: window.location.href,
            title: document.title || '',
            text: text,
            elements: elements,
            isCanvasHeavy: isCanvasHeavy,
            isSparseDom: isSparseDom,
            imageAreaRatio: imageAreaRatio,
            scrollY: Math.round(window.scrollY || document.documentElement.scrollTop || 0),
            scrollHeight: Math.round(document.documentElement.scrollHeight || 0),
            viewportWidth: vw,
            viewportHeight: vh
        });
    };

    function findElementById(id) {
        if (reverseMap.has(id)) {
            const cached = reverseMap.get(id);
            if (cached && cached.isConnected) return cached;
        }
        return document.querySelector('[data-agent-id="' + id + '"]');
    }

    function setNativeValue(el, text) {
        const tag = el.tagName.toLowerCase();
        if (el.isContentEditable) {
            el.focus();
            el.innerText = text;
            el.dispatchEvent(new InputEvent('input', { bubbles: true, data: text, inputType: 'insertText' }));
            return;
        }
        const proto = tag === 'textarea'
            ? window.HTMLTextAreaElement.prototype
            : window.HTMLInputElement.prototype;
        const descriptor = Object.getOwnPropertyDescriptor(proto, 'value');
        if (descriptor && descriptor.set) {
            descriptor.set.call(el, text);
        } else {
            el.value = text;
        }
        el.dispatchEvent(new Event('input', { bubbles: true }));
        el.dispatchEvent(new Event('change', { bubbles: true }));
    }

    window.__agentAct = function(actionObj) {
        try {
            const type = actionObj.type;
            if (type === 'click') {
                const el = findElementById(actionObj.elementId);
                if (!el) return JSON.stringify({ ok: false, message: 'Element #' + actionObj.elementId + ' not found' });
                el.scrollIntoView({ behavior: 'instant', block: 'center', inline: 'nearest' });
                const lbl = getAccessibleLabel(el) || el.tagName;
                showHighlight(el, 'Click: ' + lbl);
                el.focus && el.focus();
                const rect = el.getBoundingClientRect();
                const cx = rect.left + rect.width / 2;
                const cy = rect.top + rect.height / 2;
                const opts = { bubbles: true, cancelable: true, view: window, clientX: cx, clientY: cy };
                el.dispatchEvent(new PointerEvent('pointerdown', opts));
                el.dispatchEvent(new MouseEvent('mousedown', opts));
                el.dispatchEvent(new PointerEvent('pointerup', opts));
                el.dispatchEvent(new MouseEvent('mouseup', opts));
                el.dispatchEvent(new MouseEvent('click', opts));
                return JSON.stringify({ ok: true, message: 'Clicked "' + lbl.slice(0, 40) + '"' });
            }

            if (type === 'type') {
                const el = findElementById(actionObj.elementId);
                if (!el) return JSON.stringify({ ok: false, message: 'Input #' + actionObj.elementId + ' not found' });
                el.scrollIntoView({ behavior: 'instant', block: 'center', inline: 'nearest' });
                const lbl = getAccessibleLabel(el) || 'field';
                const text = String(actionObj.text || '');
                showHighlight(el, 'Type: ' + text.slice(0, 24));
                el.focus && el.focus();
                el.click && el.click();
                setNativeValue(el, text);
                if (actionObj.pressEnter) {
                    const kd = new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true });
                    const ku = new KeyboardEvent('keyup', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true });
                    el.dispatchEvent(kd);
                    el.dispatchEvent(ku);
                    if (el.form) {
                        try {
                            if (el.form.requestSubmit) el.form.requestSubmit();
                            else el.form.submit();
                        } catch (e) {}
                    }
                }
                return JSON.stringify({ ok: true, message: 'Typed into "' + lbl.slice(0, 35) + '"' });
            }

            if (type === 'select') {
                const el = findElementById(actionObj.elementId);
                if (!el) return JSON.stringify({ ok: false, message: 'Select #' + actionObj.elementId + ' not found' });
                el.scrollIntoView({ behavior: 'instant', block: 'center' });
                const target = String(actionObj.value || '').trim();
                showHighlight(el, 'Select: ' + target);
                if (el.tagName.toLowerCase() === 'select') {
                    let matched = null;
                    const lower = target.toLowerCase();
                    for (const opt of el.options) {
                        if (opt.value === target || opt.text.trim() === target) { matched = opt; break; }
                    }
                    if (!matched) {
                        for (const opt of el.options) {
                            if (opt.value.toLowerCase() === lower || opt.text.trim().toLowerCase().includes(lower)) {
                                matched = opt; break;
                            }
                        }
                    }
                    if (!matched) {
                        return JSON.stringify({ ok: false, message: 'Option "' + target + '" not found in select #' + actionObj.elementId });
                    }
                    el.value = matched.value;
                    el.dispatchEvent(new Event('input', { bubbles: true }));
                    el.dispatchEvent(new Event('change', { bubbles: true }));
                    return JSON.stringify({ ok: true, message: 'Selected "' + matched.text.trim() + '"' });
                } else {
                    el.click();
                    return JSON.stringify({ ok: true, message: 'Opened custom selector #' + actionObj.elementId });
                }
            }

            if (type === 'check') {
                const el = findElementById(actionObj.elementId);
                if (!el) return JSON.stringify({ ok: false, message: 'Checkbox #' + actionObj.elementId + ' not found' });
                el.scrollIntoView({ behavior: 'instant', block: 'center' });
                const desired = Boolean(actionObj.checked);
                showHighlight(el, (desired ? 'Check' : 'Uncheck'));
                const current = el.type === 'checkbox' || el.type === 'radio'
                    ? Boolean(el.checked)
                    : el.getAttribute('aria-checked') === 'true';
                if (current !== desired) {
                    el.click();
                    if ((el.type === 'checkbox' || el.type === 'radio') && Boolean(el.checked) !== desired) {
                        el.checked = desired;
                        el.dispatchEvent(new Event('input', { bubbles: true }));
                        el.dispatchEvent(new Event('change', { bubbles: true }));
                    }
                }
                return JSON.stringify({ ok: true, message: (desired ? 'Checked' : 'Unchecked') + ' #' + actionObj.elementId });
            }

            if (type === 'scroll') {
                const dir = String(actionObj.direction || 'down').toLowerCase();
                const amt = String(actionObj.amount || 'medium').toLowerCase();
                const vh = window.innerHeight || 700;
                const vw = window.innerWidth || 360;
                let px = Math.round(vh * 0.72);
                const parsedNum = parseInt(amt, 10);
                if (!isNaN(parsedNum) && parsedNum > 0) px = parsedNum;
                else if (amt === 'small') px = Math.round(vh * 0.35);
                else if (amt === 'large' || amt === 'page') px = Math.round(vh * 0.92);

                if (amt === 'top') window.scrollTo({ top: 0, behavior: 'smooth' });
                else if (amt === 'bottom') window.scrollTo({ top: document.documentElement.scrollHeight, behavior: 'smooth' });
                else if (dir === 'up') window.scrollBy({ top: -px, behavior: 'smooth' });
                else if (dir === 'left') window.scrollBy({ left: -Math.round(vw * 0.7), behavior: 'smooth' });
                else if (dir === 'right') window.scrollBy({ left: Math.round(vw * 0.7), behavior: 'smooth' });
                else window.scrollBy({ top: px, behavior: 'smooth' });
                return JSON.stringify({ ok: true, message: 'Scrolled ' + dir + ' (' + amt + ')' });
            }

            if (type === 'scroll_to') {
                const el = findElementById(actionObj.elementId);
                if (!el) return JSON.stringify({ ok: false, message: 'Element #' + actionObj.elementId + ' not found' });
                el.scrollIntoView({ behavior: 'smooth', block: 'center', inline: 'nearest' });
                showHighlight(el, 'Focus');
                return JSON.stringify({ ok: true, message: 'Scrolled to #' + actionObj.elementId });
            }

            if (type === 'extract') {
                const what = String(actionObj.what || '').trim();
                const lower = what.toLowerCase();
                let extracted = '';
                if (lower.includes('link')) {
                    const links = Array.from(document.querySelectorAll('a[href]'))
                        .filter(isElementVisible)
                        .slice(0, 40)
                        .map(a => ((a.innerText || '').trim().slice(0, 60) + ' -> ' + a.href));
                    extracted = links.join('\n');
                } else if (lower.includes('table')) {
                    const rows = Array.from(document.querySelectorAll('table tr')).slice(0, 40)
                        .map(tr => Array.from(tr.children).map(td => (td.innerText || '').replace(/\s+/g, ' ').trim()).join(' | '));
                    extracted = rows.join('\n');
                } else if (lower.includes('price') || lower.includes('قیمت')) {
                    const priceRegex = /(\$|€|£|¥|USD|EUR|تومان|ریال)\s?[\d,٬.]+|[\d,٬.]+\s?(تومان|ریال|\$|€|£|USD)/gi;
                    const bodyText = extractVisibleText(12000);
                    const lines = bodyText.split('\n').filter(l => priceRegex.test(l) || /\d[\d,٬]{2,}/.test(l));
                    extracted = lines.slice(0, 50).join('\n');
                } else {
                    const bodyText = extractVisibleText(9000);
                    if (what.length >= 2) {
                        const keywords = lower.split(/\s+/).filter(w => w.length > 2);
                        const lines = bodyText.split('\n');
                        const matched = lines.filter(l => keywords.some(k => l.toLowerCase().includes(k)));
                        extracted = (matched.length >= 3 ? matched.slice(0, 60).join('\n') : bodyText.slice(0, 4500));
                    } else {
                        extracted = bodyText.slice(0, 4500);
                    }
                }
                return JSON.stringify({ ok: true, message: 'Extracted ' + extracted.length + ' chars', data: extracted.slice(0, 4500) });
            }

            return JSON.stringify({ ok: false, message: 'Unsupported JS action: ' + type });
        } catch (err) {
            return JSON.stringify({ ok: false, message: 'JS error: ' + String(err) });
        }
    };

    window.__agentCheckMatch = function(selectorOrText) {
        const q = String(selectorOrText || '').trim();
        if (!q) return true;
        try {
            const el = document.querySelector(q);
            if (el && isElementVisible(el)) return true;
        } catch (e) {}
        const bodyText = (document.body && document.body.innerText) ? document.body.innerText : '';
        return bodyText.toLowerCase().includes(q.toLowerCase());
    };

    window.__agentGetElementMeta = function(id) {
        const el = findElementById(id);
        if (!el) return JSON.stringify({ found: false });
        return JSON.stringify({
            found: true,
            tag: el.tagName.toLowerCase(),
            type: (el.getAttribute('type') || '').toLowerCase(),
            label: getAccessibleLabel(el),
            role: el.getAttribute('role') || ''
        });
    };

    window.__agentTrackDomMutation = function() {
        window.__agentLastMutationTs = Date.now();
        if (window.__agentMutationObserver) return;
        try {
            window.__agentMutationObserver = new MutationObserver(function() {
                window.__agentLastMutationTs = Date.now();
            });
            if (document.documentElement) {
                window.__agentMutationObserver.observe(document.documentElement, {
                    childList: true, subtree: true, attributes: true
                });
            }
        } catch (e) {}
    };

    window.__agentMsSinceLastMutation = function() {
        if (!window.__agentLastMutationTs) return 9999;
        return Date.now() - window.__agentLastMutationTs;
    };

    window.__agentSetDarkModeCss = function(enable) {
        const id = '__agent_fallback_dark_css';
        const existing = document.getElementById(id);
        if (!enable) {
            if (existing) existing.remove();
            return;
        }
        if (existing) return;
        const style = document.createElement('style');
        style.id = id;
        style.textContent = 'html { filter: invert(0.92) hue-rotate(180deg) !important; background: #111 !important; } img, video, picture, canvas, iframe { filter: invert(1) hue-rotate(180deg) !important; }';
        (document.head || document.documentElement).appendChild(style);
    };

    window.__agentPageHints = function() {
        const hasForm = document.querySelectorAll('form input:not([type=hidden]), textarea, select').length >= 2;
        const text = (document.body && document.body.innerText) ? document.body.innerText.slice(0, 4000) : '';
        const hasPrices = /(\$|€|£|تومان|ریال)\s?\d|\d+\s?(تومان|ریال|USD|EUR)/i.test(text);
        const isPersian = /[\u0600-\u06FF]{8,}/.test(text);
        return JSON.stringify({ hasForm: hasForm, hasPrices: hasPrices, isPersian: isPersian });
    };
})();
