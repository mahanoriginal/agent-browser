(function() {
    if (window.__agentBrowserRuntimeReady) return;
    window.__agentBrowserRuntimeReady = true;

    let nextElementId = 1;
    const idToElement = new WeakMap();
    const reverseMap = new Map();

    function isElementVisible(el) {
        if (!el || el.nodeType !== 1) return false;
        const win = (el.ownerDocument && el.ownerDocument.defaultView) || window;
        const style = win.getComputedStyle(el);
        if (!style) return false;
        if (style.display === 'none' || style.visibility === 'hidden' || parseFloat(style.opacity) === 0) {
            return false;
        }
        const rect = el.getBoundingClientRect();
        if (rect.width < 2 || rect.height < 2) return false;
        return true;
    }

    function getAccessibleLabel(el) {
        const doc = el.ownerDocument || document;
        const ariaLabel = el.getAttribute('aria-label');
        if (ariaLabel && ariaLabel.trim()) return ariaLabel.trim();

        const labelledBy = el.getAttribute('aria-labelledby');
        if (labelledBy) {
            const parts = labelledBy.split(/\s+/).map(id => {
                const ref = doc.getElementById(id);
                return ref ? (ref.innerText || ref.textContent || '').trim() : '';
            }).filter(Boolean);
            if (parts.length) return parts.join(' ');
        }

        if (el.id) {
            try {
                const assoc = doc.querySelector('label[for="' + CSS.escape(el.id) + '"]');
                if (assoc && assoc.innerText && assoc.innerText.trim()) {
                    return assoc.innerText.trim();
                }
            } catch (e) {}
        }

        const parentLabel = el.closest && el.closest('label');
        if (parentLabel) {
            const clone = parentLabel.cloneNode(true);
            clone.querySelectorAll('input,select,textarea,button').forEach(n => n.remove());
            const txt = (clone.textContent || '').trim();
            if (txt) return txt;
        }

        const placeholder = el.getAttribute('placeholder') || el.getAttribute('data-placeholder');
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
            const win = (el.ownerDocument && el.ownerDocument.defaultView) || window;
            const style = win.getComputedStyle(el);
            if (style.cursor === 'pointer' && el.children.length <= 3) {
                const text = (el.innerText || '').trim();
                if (text.length > 0 && text.length <= 120) return true;
            }
        } catch (e) {}
        return false;
    }

    function collectElements(root, out, offsetX, offsetY) {
        const doc = root.ownerDocument || (root.nodeType === 9 ? root : document);
        const walker = doc.createTreeWalker(root, NodeFilter.SHOW_ELEMENT, null);
        let node = walker.currentNode;
        while (node) {
            if (node.nodeType === 1) {
                const tag = node.tagName.toLowerCase();
                if (tag !== 'script' && tag !== 'style' && tag !== 'noscript' && tag !== 'svg') {
                    if (isInteractive(node) && isElementVisible(node)) {
                        const r = node.getBoundingClientRect();
                        out.push({
                            el: node,
                            rect: {
                                left: r.left + offsetX,
                                top: r.top + offsetY,
                                right: r.right + offsetX,
                                bottom: r.bottom + offsetY,
                                width: r.width,
                                height: r.height
                            }
                        });
                    }
                    if (node.shadowRoot) {
                        collectElements(node.shadowRoot, out, offsetX, offsetY);
                    }
                    // Safely traverse same-origin iframes (cross-origin throws SecurityError and is skipped)
                    if (tag === 'iframe' && isElementVisible(node)) {
                        try {
                            const frameDoc = node.contentDocument;
                            if (frameDoc && frameDoc.body) {
                                const fr = node.getBoundingClientRect();
                                collectElements(frameDoc.body, out, offsetX + fr.left, offsetY + fr.top);
                            }
                        } catch (e) {}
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

            const win = (node.ownerDocument && node.ownerDocument.defaultView) || window;
            const style = win.getComputedStyle(node);
            if (style && (style.display === 'none' || style.visibility === 'hidden')) return;

            if (node.tagName === 'IFRAME') {
                try {
                    if (node.contentDocument && node.contentDocument.body) {
                        walk(node.contentDocument.body);
                    }
                } catch (e) {}
                return;
            }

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

    function showHighlight(el, labelText, accentColor) {
        window.__agentClearHighlight();
        if (!el) return;
        const color = accentColor || '#38BDF8';
        const rect = el.getBoundingClientRect();
        const ring = document.createElement('div');
        ring.id = '__agent_highlight_ring';
        ring.style.cssText = [
            'position:fixed',
            'left:' + Math.max(0, rect.left - 4) + 'px',
            'top:' + Math.max(0, rect.top - 4) + 'px',
            'width:' + Math.min(window.innerWidth, rect.width + 8) + 'px',
            'height:' + Math.min(window.innerHeight, rect.height + 8) + 'px',
            'border:2.5px solid ' + color,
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
                'border:1px solid ' + color,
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
            collectElements(document.body, found, 0, 0);
        }

        const elements = [];
        reverseMap.clear();

        const scored = found.map(item => {
            const rect = item.rect;
            const inVp = rect.bottom >= 0 && rect.top <= vh && rect.right >= 0 && rect.left <= vw;
            return { el: item.el, rect, inVp };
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
        const win = (el.ownerDocument && el.ownerDocument.defaultView) || window;
        const doc = el.ownerDocument || document;
        const tag = el.tagName.toLowerCase();

        if (el.isContentEditable) {
            el.focus();
            try {
                const range = doc.createRange();
                range.selectNodeContents(el);
                const sel = win.getSelection();
                if (sel) {
                    sel.removeAllRanges();
                    sel.addRange(range);
                }
                if (doc.execCommand && doc.execCommand('insertText', false, text)) {
                    const current = (el.innerText || el.textContent || '').trim();
                    if (current.length > 0 || text.length === 0) {
                        el.dispatchEvent(new InputEvent('input', { bubbles: true, data: text, inputType: 'insertText' }));
                        return;
                    }
                }
            } catch (e) {}

            // Fallback for rich editors (ProseMirror/Quill) that reject execCommand
            try {
                el.dispatchEvent(new InputEvent('beforeinput', { bubbles: true, cancelable: true, data: text, inputType: 'insertText' }));
            } catch (e) {}
            el.innerHTML = '';
            const lines = String(text).split('\n');
            lines.forEach((line, idx) => {
                const p = doc.createElement('p');
                if (line.length === 0) {
                    p.appendChild(doc.createElement('br'));
                } else {
                    p.textContent = line;
                }
                el.appendChild(p);
            });
            el.dispatchEvent(new InputEvent('input', { bubbles: true, data: text, inputType: 'insertText' }));
            el.dispatchEvent(new Event('change', { bubbles: true }));
            return;
        }

        const prevVal = el.value;
        try {
            el.dispatchEvent(new InputEvent('beforeinput', {
                bubbles: true,
                cancelable: true,
                data: text,
                inputType: 'insertText'
            }));
        } catch (e) {}
        const proto = tag === 'textarea'
            ? win.HTMLTextAreaElement.prototype
            : win.HTMLInputElement.prototype;
        const descriptor = Object.getOwnPropertyDescriptor(proto, 'value');
        if (descriptor && descriptor.set) {
            descriptor.set.call(el, text);
        } else {
            el.value = text;
        }
        // Reset React's internal _valueTracker so React controlled inputs register the change
        if (el._valueTracker) {
            try { el._valueTracker.setValue(prevVal === text ? '' : prevVal); } catch (e) {}
        }
        try {
            if (typeof el.setSelectionRange === 'function') {
                el.setSelectionRange(text.length, text.length);
            }
        } catch (e) {}
        el.dispatchEvent(new InputEvent('input', { bubbles: true, data: text, inputType: 'insertText' }));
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
                const win = (el.ownerDocument && el.ownerDocument.defaultView) || window;
                const opts = { bubbles: true, cancelable: true, view: win, clientX: cx, clientY: cy };
                el.dispatchEvent(new PointerEvent('pointerdown', opts));
                el.dispatchEvent(new MouseEvent('mousedown', opts));
                el.dispatchEvent(new PointerEvent('pointerup', opts));
                el.dispatchEvent(new MouseEvent('mouseup', opts));
                el.click();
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
                    const kd = new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true });
                    const kp = new KeyboardEvent('keypress', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true });
                    const ku = new KeyboardEvent('keyup', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true });
                    el.dispatchEvent(kd);
                    el.dispatchEvent(kp);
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

    // =========================================================================
    // ORACLE TAB RELAY ("Brain Tab") — Generic AI Chat Detection & Extraction
    // Supports DeepSeek, ChatGPT, Gemini Web, Claude, Perplexity, Poe, Qwen, etc.
    // =========================================================================

    function collectDeepNodes(root, selector, out) {
        try {
            root.querySelectorAll(selector).forEach(el => out.push(el));
        } catch (e) {}
        const all = root.querySelectorAll ? root.querySelectorAll('*') : [];
        for (let i = 0; i < all.length; i++) {
            if (all[i].shadowRoot) {
                collectDeepNodes(all[i].shadowRoot, selector, out);
            }
        }
    }

    function findOracleComposer() {
        const vw = window.innerWidth || 360;
        const vh = window.innerHeight || 720;
        const candidates = [];
        collectDeepNodes(document, 'textarea, [contenteditable="true"], [contenteditable=""], [role="textbox"], input[type="text"], input[type="search"], input:not([type])', candidates);

        const promptHintRegex = /(message|ask|chat|prompt|type|send|anything|question|deepseek|chatgpt|claude|gemini|reply|talk|پیام|بپرس|سوال|بنویس|ارسال|چت|پاسخ)/i;
        let best = null;
        let bestScore = -999;

        for (let i = 0; i < candidates.length; i++) {
            const el = candidates[i];
            if (!isElementVisible(el)) continue;
            if (el.disabled || el.readOnly || el.getAttribute('aria-disabled') === 'true') continue;
            const rect = el.getBoundingClientRect();
            if (rect.width < 80 || rect.height < 18) continue;

            const tag = el.tagName.toLowerCase();
            const isEditable = tag === 'textarea' || el.isContentEditable || el.getAttribute('role') === 'textbox';
            let score = 0;

            if (tag === 'textarea') score += 40;
            else if (el.isContentEditable) score += 38;
            else if (el.getAttribute('role') === 'textbox') score += 32;
            else score += 10;

            if (rect.bottom > vh * 0.45) score += 22;
            if (rect.bottom > vh * 0.65) score += 18;
            if (rect.width >= vw * 0.42) score += 18;
            if (rect.height >= 32) score += 8;

            const hintStr = [
                el.getAttribute('placeholder') || '',
                el.getAttribute('data-placeholder') || '',
                el.getAttribute('aria-label') || '',
                el.getAttribute('id') || '',
                el.getAttribute('name') || '',
                el.getAttribute('class') || ''
            ].join(' ');
            if (promptHintRegex.test(hintStr)) score += 32;

            // Penalize top-bar search inputs or nav/header inputs
            if (el.closest('header, nav') && rect.top < vh * 0.25) score -= 45;
            if ((el.getAttribute('type') || '').toLowerCase() === 'search' && rect.top < vh * 0.3) score -= 35;

            if (score > bestScore && isEditable || (score > bestScore && score > 25)) {
                bestScore = score;
                best = el;
            }
        }
        return best;
    }

    function describeOracleElement(el, rect, isDisabled) {
        if (!el) return 'none';
        const tag = (el.tagName || '').toLowerCase();
        const cls = (typeof el.className === 'string' ? el.className : '')
            .trim().split(/\s+/).filter(Boolean).slice(0, 3).join('.');
        const aria = (el.getAttribute('aria-label') || el.getAttribute('title') || el.getAttribute('data-testid') || '').trim().slice(0, 28);
        const rStr = rect
            ? Math.round(rect.left) + ',' + Math.round(rect.top) + ' ' + Math.round(rect.width) + 'x' + Math.round(rect.height)
            : '?';
        const state = isDisabled ? 'disabled' : 'enabled';
        return tag + (cls ? '.' + cls : '') + (aria ? ' [' + aria + ']' : '') + ' (' + rStr + ') ' + state;
    }

    function getOracleViewportMetrics() {
        const vv = window.visualViewport;
        return {
            vw: (vv && vv.width > 0) ? vv.width : (window.innerWidth || 360),
            vh: (vv && vv.height > 0) ? vv.height : (window.innerHeight || 720),
            offX: (vv && typeof vv.offsetLeft === 'number') ? vv.offsetLeft : 0,
            offY: (vv && typeof vv.offsetTop === 'number') ? vv.offsetTop : 0,
            dpr: window.devicePixelRatio || 1
        };
    }

    function isOracleButtonDisabled(btn) {
        if (!btn) return true;
        if (btn.disabled || btn.hasAttribute('disabled')) return true;
        if (btn.getAttribute('aria-disabled') === 'true') return true;
        const cls = typeof btn.className === 'string' ? btn.className : '';
        if (/(^|[\s_-])disabled($|[\s_-])/i.test(cls)) return true;
        try {
            const st = window.getComputedStyle(btn);
            if (st.pointerEvents === 'none') return true;
            if (st.cursor === 'not-allowed') return true;
            const op = parseFloat(st.opacity);
            if (!isNaN(op) && op < 0.45) return true;
        } catch (e) {}
        return false;
    }

    function findOracleSendButton(composerEl) {
        const vp = getOracleViewportMetrics();
        const vw = vp.vw;
        const vh = vp.vh;
        const sendRegex = /(send|submit|ask|arrow-up|up-arrow|paper-plane|ارسال|بفرست)/i;
        const rejectRegex = /(stop|cancel|attach|upload|paperclip|clip|file|image|photo|camera|mic|voice|audio|record|dictate|speech|new chat|sidebar|menu|copy|edit|regenerate|search|globe|deepthink|r1|reason|think|web|model|plus|add|توقف|ضمیمه|فایل|صدا|میکروفون|کپی|جستجو|تفکر)/i;
        const selector = 'button, [role="button"], input[type="submit"], [class*="ds-icon-button"]';

        // Collect buttons near composer (walk up to 6 parent containers)
        const pool = new Set();
        let parent = composerEl ? composerEl.parentElement : null;
        for (let depth = 0; depth < 6 && parent; depth++) {
            const btns = [];
            collectDeepNodes(parent, selector, btns);
            btns.forEach(b => pool.add(b));
            if (pool.size >= 14) break;
            parent = parent.parentElement;
        }
        if (pool.size === 0) {
            const fallback = [];
            collectDeepNodes(document, selector, fallback);
            fallback.forEach(b => pool.add(b));
        }

        const compRect = composerEl
            ? composerEl.getBoundingClientRect()
            : { left: 0, right: vw, top: vh * 0.7, bottom: vh, width: vw, height: vh * 0.2 };
        let isRtl = false;
        try {
            const dirTarget = (composerEl && composerEl.parentElement) || composerEl || document.documentElement;
            isRtl = (window.getComputedStyle(dirTarget).direction === 'rtl');
        } catch (e) {}

        const candidates = [];
        pool.forEach(btn => {
            if (!isElementVisible(btn)) return;
            if (btn === composerEl || (composerEl && btn.contains(composerEl))) return;
            const r = btn.getBoundingClientRect();
            if (r.width < 16 || r.height < 16 || r.width > vw * 0.5 || r.height > 90) return;

            const meta = [
                btn.getAttribute('aria-label') || '',
                btn.getAttribute('title') || '',
                btn.getAttribute('data-testid') || '',
                btn.getAttribute('id') || '',
                typeof btn.className === 'string' ? btn.className : '',
                (btn.innerText || btn.textContent || '').trim().slice(0, 40)
            ].join(' ');

            if (rejectRegex.test(meta) && !sendRegex.test(meta)) return;
            // Reject unlabeled file-upload / attach wrapper triggers
            if (btn.querySelector && btn.querySelector('input[type="file"]')) return;

            candidates.push({ btn: btn, r: r, meta: meta });
        });

        // Deduplicate wrapper elements that strictly contain another valid button candidate
        const filtered = candidates.filter(c =>
            !candidates.some(other => other !== c && c.btn.contains(other.btn))
        );

        // Compute extreme end-edge (rightmost in LTR, leftmost in RTL) of composer action row
        let extremeEnd = isRtl ? 999999 : -1;
        filtered.forEach(c => {
            const vertNear = c.r.top >= compRect.top - 100 && c.r.bottom <= compRect.bottom + 140;
            if (!vertNear) return;
            if (isRtl) {
                if (c.r.left < extremeEnd) extremeEnd = c.r.left;
            } else {
                if (c.r.right > extremeEnd) extremeEnd = c.r.right;
            }
        });

        let best = null;
        let bestScore = -999;

        filtered.forEach(({ btn, r, meta }) => {
            const isDisabled = isOracleButtonDisabled(btn);
            let score = 0;

            if ((btn.getAttribute('type') || '').toLowerCase() === 'submit') score += 35;
            if (/send|submit/i.test(btn.getAttribute('data-testid') || '')) score += 48;
            if (sendRegex.test(meta)) score += 40;

            const hasSvg = Boolean(btn.querySelector && btn.querySelector('svg'));
            if (hasSvg) score += 14;

            // Spatial proximity to composer (bottom-end of composer container)
            const vertNear = r.top >= compRect.top - 100 && r.bottom <= compRect.bottom + 140;
            if (vertNear) score += 24;
            if (r.top >= compRect.top - 10) score += 10;

            const onEndHalf = isRtl
                ? (r.right <= compRect.left + compRect.width * 0.45)
                : (r.left >= compRect.left + compRect.width * 0.55);
            if (onEndHalf) score += 16;

            // Critical DeepSeek tie-breaker: end-most (rightmost in LTR) button in composer row
            const atExtremeEnd = vertNear && (isRtl
                ? (extremeEnd < 999999 && Math.abs(r.left - extremeEnd) <= 14)
                : (extremeEnd > 0 && Math.abs(r.right - extremeEnd) <= 14));
            if (atExtremeEnd) score += 28;

            // Filled / circular send control bonus (distinguishes blue send circle from transparent attach icon)
            try {
                const st = window.getComputedStyle(btn);
                const bg = (st.backgroundColor || '').replace(/\s+/g, '');
                const hasSolidBg = bg && bg !== 'transparent' && bg !== 'rgba(0,0,0,0)';
                const br = parseFloat(st.borderTopLeftRadius) || 0;
                if (hasSolidBg && hasSvg) score += 14;
                if (br >= 10 && Math.abs(r.width - r.height) <= 10) score += 8;
            } catch (e) {}

            // Penalize text-label pill toggles (e.g. DeepThink / Search) that escaped regex
            const visibleTxt = (btn.innerText || btn.textContent || '').trim();
            if (visibleTxt.length > 0 && !sendRegex.test(visibleTxt) && visibleTxt.length <= 24) {
                score -= 22;
            }

            if (!isDisabled) score += 20;
            else score -= 18;

            if (score > bestScore) {
                bestScore = score;
                best = {
                    btn: btn,
                    disabled: isDisabled,
                    score: score,
                    cx: (r.left + r.width / 2) - vp.offX,
                    cy: (r.top + r.height / 2) - vp.offY,
                    vw: vw,
                    vh: vh,
                    dpr: vp.dpr,
                    debugDesc: describeOracleElement(btn, r, isDisabled)
                };
            }
        });

        return (best && best.score >= 25) ? best : null;
    }

    function hasOracleGeneratingIndicator() {
        const stopRegex = /(stop generating|stop responding|stop response|stop streaming|cancel generation|\bstop\b|توقف)/i;
        const buttons = [];
        collectDeepNodes(document, 'button, [role="button"]', buttons);
        for (let i = 0; i < buttons.length; i++) {
            const b = buttons[i];
            if (!isElementVisible(b)) continue;
            const meta = [
                b.getAttribute('aria-label') || '',
                b.getAttribute('title') || '',
                b.getAttribute('data-testid') || '',
                (b.innerText || b.textContent || '').trim().slice(0, 40)
            ].join(' ');
            if (stopRegex.test(meta) && !/voice|audio|mic|record/i.test(meta)) {
                return true;
            }
            if (/stop-button|stop-generating/i.test(b.getAttribute('data-testid') || '')) {
                return true;
            }
        }

        // Streaming / busy DOM markers
        const busySelectors = [
            '[aria-busy="true"]',
            '[data-is-streaming="true"]',
            '.result-streaming',
            '.streaming-indicator',
            '[class*="ds-loading"]',
            '[class*="typing-indicator"]',
            'mat-progress-bar'
        ];
        for (let s = 0; s < busySelectors.length; s++) {
            const found = [];
            collectDeepNodes(document, busySelectors[s], found);
            for (let j = 0; j < found.length; j++) {
                if (isElementVisible(found[j])) return true;
            }
        }

        return false;
    }

    function clickContinueGeneratingIfPresent() {
        const contRegex = /^(continue generating|continue response|continue|ادامه تولید|ادامه پاسخ|ادامه)$/i;
        const buttons = [];
        collectDeepNodes(document, 'button, [role="button"]', buttons);
        for (let i = 0; i < buttons.length; i++) {
            const b = buttons[i];
            if (!isElementVisible(b) || b.disabled) continue;
            const txt = (b.innerText || b.textContent || b.getAttribute('aria-label') || '').trim();
            if (contRegex.test(txt)) {
                b.click();
                return true;
            }
        }
        return false;
    }

    function cleanMessageText(rootNode) {
        if (!rootNode) return '';
        const clone = rootNode.cloneNode(true);
        const stripSelectors = [
            'button', '[role="button"]', 'svg', 'script', 'style', 'noscript', 'nav', 'footer',
            'time', '[aria-hidden="true"]',
            '[class*="toolbar"]', '[class*="action-bar"]', '[class*="actions"]',
            '[class*="feedback"]', '[class*="copy-btn"]', '[class*="copy-button"]',
            '[class*="code-header"]', '[class*="citation"]', '[class*="source-chip"]'
        ].join(',');
        try {
            clone.querySelectorAll(stripSelectors).forEach(n => n.remove());
        } catch (e) {}

        // Walk clone to preserve line breaks, list items, and code blocks cleanly
        const lines = [];
        function walkClean(node) {
            if (!node) return;
            if (node.nodeType === Node.TEXT_NODE) {
                const val = node.nodeValue || '';
                if (val.length > 0) lines.push(val);
                return;
            }
            if (node.nodeType !== Node.ELEMENT_NODE) return;
            const tag = node.tagName.toLowerCase();
            if (tag === 'br') {
                lines.push('\n');
                return;
            }
            if (tag === 'pre') {
                const codeText = (node.textContent || '').trim();
                if (codeText) {
                    lines.push('\n```\n' + codeText + '\n```\n');
                }
                return;
            }
            const isBlock = /^(p|div|li|h[1-6]|tr|blockquote|section|article)$/.test(tag);
            if (tag === 'li') lines.push('\n- ');
            else if (isBlock) lines.push('\n');

            for (let i = 0; i < node.childNodes.length; i++) {
                walkClean(node.childNodes[i]);
            }
            if (isBlock) lines.push('\n');
        }
        walkClean(clone);

        let text = lines.join('')
            .replace(/\r\n/g, '\n')
            .replace(/[ \t]+\n/g, '\n')
            .replace(/\n{3,}/g, '\n\n')
            .trim();

        // Remove common trailing chrome lines if any slipped through
        const chromeLineRegex = /^(copy|copied|copy code|regenerate|retry|edit|share|good response|bad response|like|dislike|read aloud|کپی|تولید مجدد)$/i;
        const cleanedLines = text.split('\n').filter(l => !chromeLineRegex.test(l.trim()));
        return cleanedLines.join('\n').trim();
    }

    function getAssistantContainers() {
        const selectorGroups = [
            // Tier 1: Platform-specific explicit assistant containers
            '[data-message-author-role="assistant"]',
            'model-response',
            'message-content',
            '.ds-markdown',
            '[class*="ds-markdown"]',
            '[data-testid*="assistant-message"]',
            '[data-testid*="model-response"]',
            '.font-claude-message',
            '.font-claude-response',
            '[class*="model-response"]',
            // Tier 2: Generic semantic assistant / markdown blocks
            '[class*="assistant-message"]',
            '[class*="assistant_message"]',
            '[class*="bot-message"]',
            '[class*="ai-message"]',
            '[class*="response-content"]',
            'main .markdown',
            'main .prose',
            'article .markdown'
        ];

        const matched = [];
        for (let g = 0; g < selectorGroups.length; g++) {
            const list = [];
            collectDeepNodes(document, selectorGroups[g], list);
            const valid = list.filter(el => {
                if (!isElementVisible(el)) return false;
                if (el.closest('nav, header, aside, form')) return false;
                if (el.closest('[data-message-author-role="user"], user-query, [class*="user-message"]')) return false;
                const t = (el.innerText || el.textContent || '').trim();
                return t.length > 0;
            });
            if (valid.length > 0) {
                valid.forEach(v => matched.push(v));
                // Stop after first high-confidence tier finds results (unless DeepSeek/ChatGPT has nested markdown)
                if (g <= 9) break;
            }
        }

        // Deduplicate nested containers (keep outermost when one wraps another)
        const deduped = matched.filter(el => !matched.some(other => other !== el && other.contains(el)));
        return deduped;
    }

    function getMainColumnText() {
        const main = document.querySelector('main') || document.querySelector('[role="main"]') || document.body;
        if (!main) return '';
        return cleanMessageText(main);
    }

    window.__agentOracleSnapshot = function() {
        const containers = getAssistantContainers();
        const lastEl = containers.length > 0 ? containers[containers.length - 1] : null;
        const lastText = lastEl ? cleanMessageText(lastEl) : '';
        const mainText = getMainColumnText();
        return JSON.stringify({
            assistantCount: containers.length,
            lastAssistantText: lastText.slice(0, 2000),
            lastAssistantLen: lastText.length,
            mainTextLen: mainText.length,
            mainTextTail: mainText.slice(-500)
        });
    };

    window.__agentOracleFocusEnd = function() {
        try {
            const composer = findOracleComposer();
            if (!composer) return JSON.stringify({ ok: false });
            composer.scrollIntoView({ behavior: 'instant', block: 'center' });
            composer.focus();
            if (composer.isContentEditable) {
                const doc = composer.ownerDocument || document;
                const win = (doc && doc.defaultView) || window;
                const range = doc.createRange();
                range.selectNodeContents(composer);
                range.collapse(false);
                const sel = win.getSelection();
                if (sel) {
                    sel.removeAllRanges();
                    sel.addRange(range);
                }
            } else if (typeof composer.setSelectionRange === 'function') {
                const len = String(composer.value || '').length;
                composer.setSelectionRange(len, len);
            }
            const r = composer.getBoundingClientRect();
            const vp = getOracleViewportMetrics();
            return JSON.stringify({
                ok: true,
                cx: (r.left + r.width / 2) - vp.offX,
                cy: (r.top + r.height / 2) - vp.offY,
                vw: vp.vw,
                vh: vp.vh,
                dpr: vp.dpr
            });
        } catch (e) {
            return JSON.stringify({ ok: false });
        }
    };

    window.__agentOracleSubmit = function(payload) {
        try {
            const questionText = String(payload.text || '').trim();
            const method = String(payload.method || 'auto');
            if (!questionText) return JSON.stringify({ ok: false, message: 'Empty question', debugButton: '' });

            const composer = findOracleComposer();
            if (!composer) {
                return JSON.stringify({ ok: false, message: 'Could not find a chat input box on the Oracle tab.', debugButton: '' });
            }

            composer.scrollIntoView({ behavior: 'instant', block: 'center' });
            showHighlight(composer, 'Oracle: typing question', '#A78BFA');
            composer.focus();
            composer.click();
            if (method !== 'click_only' && method !== 'js_click' && method !== 'enter') {
                setNativeValue(composer, questionText);
            }
            const sendInfo = findOracleSendButton(composer);
            const debugButton = sendInfo ? sendInfo.debugDesc : 'none';
            if (method === 'type_only') {
                return JSON.stringify({
                    ok: true,
                    methodUsed: 'type_only',
                    message: 'Typed, awaiting send',
                    debugButton: debugButton
                });
            }

            let usedMethod = 'none';

            if ((method === 'auto' || method === 'button' || method === 'click_only' || method === 'js_click') && sendInfo && !sendInfo.disabled) {
                showHighlight(sendInfo.btn, 'Oracle: sending', '#A78BFA');
                const r = sendInfo.btn.getBoundingClientRect();
                const opts = { bubbles: true, cancelable: true, view: window, clientX: r.left + r.width / 2, clientY: r.top + r.height / 2 };
                sendInfo.btn.dispatchEvent(new PointerEvent('pointerdown', opts));
                sendInfo.btn.dispatchEvent(new MouseEvent('mousedown', opts));
                sendInfo.btn.dispatchEvent(new PointerEvent('pointerup', opts));
                sendInfo.btn.dispatchEvent(new MouseEvent('mouseup', opts));
                sendInfo.btn.click();
                usedMethod = 'js_button';
            } else {
                // Dispatch Enter on the composer (without shiftKey so chat submits)
                composer.focus();
                const evOpts = { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, shiftKey: false, bubbles: true, cancelable: true };
                composer.dispatchEvent(new KeyboardEvent('keydown', evOpts));
                composer.dispatchEvent(new KeyboardEvent('keypress', evOpts));
                composer.dispatchEvent(new KeyboardEvent('keyup', evOpts));
                if (composer.form && method !== 'enter') {
                    try {
                        if (composer.form.requestSubmit) composer.form.requestSubmit();
                    } catch (e) {}
                }
                usedMethod = 'enter';
            }

            return JSON.stringify({
                ok: true,
                methodUsed: usedMethod,
                message: 'Submitted via ' + usedMethod,
                debugButton: debugButton
            });
        } catch (err) {
            return JSON.stringify({ ok: false, message: 'Oracle submit error: ' + String(err), debugButton: '' });
        }
    };

    window.__agentOracleSendState = function() {
        try {
            const composer = findOracleComposer();
            const vp = getOracleViewportMetrics();
            if (!composer) {
                return JSON.stringify({
                    found: false, disabled: true, composerLen: 0,
                    cx: -1, cy: -1, vw: vp.vw, vh: vp.vh, dpr: vp.dpr, debugDesc: 'no-composer'
                });
            }
            const info = findOracleSendButton(composer);
            let cx = -1, cy = -1, desc = 'none';
            if (info && info.btn) {
                info.btn.scrollIntoView({ behavior: 'instant', block: 'nearest' });
                const r = info.btn.getBoundingClientRect();
                const vpNow = getOracleViewportMetrics();
                cx = (r.left + r.width / 2) - vpNow.offX;
                cy = (r.top + r.height / 2) - vpNow.offY;
                desc = describeOracleElement(info.btn, r, info.disabled);
                showHighlight(info.btn, 'Oracle: send target', '#A78BFA');
            }
            const text = composer.isContentEditable
                ? (composer.innerText || composer.textContent || '')
                : String(composer.value || '');
            return JSON.stringify({
                found: !!info,
                disabled: info ? !!info.disabled : true,
                composerLen: text.trim().length,
                cx: cx,
                cy: cy,
                vw: vp.vw,
                vh: vp.vh,
                dpr: vp.dpr,
                debugDesc: desc
            });
        } catch (e) {
            return JSON.stringify({
                found: false, disabled: true, composerLen: 0,
                cx: -1, cy: -1, vw: 0, vh: 0, dpr: 1, debugDesc: 'error'
            });
        }
    };

    window.__agentOracleVerifySubmitted = function(baseline) {
        try {
            const composer = findOracleComposer();
            let composerText = '';
            if (composer) {
                composerText = composer.isContentEditable
                    ? (composer.innerText || composer.textContent || '').trim()
                    : String(composer.value || '').trim();
            }
            const generating = hasOracleGeneratingIndicator();
            const containers = getAssistantContainers();
            const newContainer = containers.length > (baseline.assistantCount || 0);
            const mainText = getMainColumnText();
            const mainGrew = mainText.length > (baseline.mainTextLen || 0) + 12;

            const submitted = generating || newContainer || mainGrew;
            return JSON.stringify({
                submitted: submitted,
                composerCleared: composerText.length === 0,
                isGenerating: generating,
                assistantCount: containers.length
            });
        } catch (e) {
            return JSON.stringify({ submitted: false });
        }
    };

    window.__agentOraclePollState = function(baseline) {
        try {
            const clickedContinue = clickContinueGeneratingIfPresent();
            const isGenerating = hasOracleGeneratingIndicator();
            const containers = getAssistantContainers();
            const MAX_LEN = 20000;

            let rawAnswer = '';
            let isNew = false;

            if (containers.length > 0) {
                const lastEl = containers[containers.length - 1];
                const lastText = cleanMessageText(lastEl);
                const prevCount = baseline.assistantCount || 0;
                const prevHead = baseline.lastAssistantText || '';
                const prevLen = baseline.lastAssistantLen || 0;

                if (containers.length > prevCount) {
                    isNew = true;
                    rawAnswer = lastText;
                } else if (lastText.length > 0 && (lastText.slice(0, 2000) !== prevHead || lastText.length !== prevLen)) {
                    isNew = true;
                    rawAnswer = lastText;
                } else if (lastText.length > 0 && getMainColumnText().length > (baseline.mainTextLen || 0) + 5) {
                    // Identical repeat answer (e.g. "B" again): page grew with the new
                    // user message even though assistant text matches the previous one.
                    isNew = true;
                    rawAnswer = lastText;
                }
            }

            // Fallback: diff main chat column text appended since baseline
            if (!isNew) {
                const mainText = getMainColumnText();
                const tail = baseline.mainTextTail || '';
                if (tail && mainText.length > (baseline.mainTextLen || 0) + 20) {
                    const idx = mainText.lastIndexOf(tail);
                    if (idx !== -1) {
                        const added = mainText.slice(idx + tail.length).trim();
                        if (added.length > 15) {
                            isNew = true;
                            rawAnswer = added;
                        }
                    }
                } else if (!tail && mainText.length > (baseline.mainTextLen || 0) + 20) {
                    isNew = true;
                    rawAnswer = mainText;
                }
            }

            let truncated = false;
            if (rawAnswer.length > MAX_LEN) {
                rawAnswer = rawAnswer.slice(0, MAX_LEN) + '\n\n[Truncated at 20,000 characters]';
                truncated = true;
            }

            return JSON.stringify({
                isGenerating: isGenerating,
                assistantCount: containers.length,
                lastAssistantText: rawAnswer,
                isNewResponse: isNew,
                clickedContinue: clickedContinue,
                truncated: truncated
            });
        } catch (err) {
            return JSON.stringify({
                isGenerating: false,
                assistantCount: 0,
                lastAssistantText: '',
                isNewResponse: false,
                clickedContinue: false,
                truncated: false
            });
        }
    };

    // =========================================================================
    // ORACLE READINESS CHECK (v1.2.0 — Background cold-start wait)
    // =========================================================================

    window.__agentOracleReady = function() {
        try {
            const rs = document.readyState || 'loading';
            const composer = findOracleComposer();
            return JSON.stringify({
                readyState: rs,
                hasComposer: Boolean(composer),
                visibilityState: document.visibilityState || 'visible',
                hidden: Boolean(document.hidden)
            });
        } catch (e) {
            return JSON.stringify({ readyState: 'loading', hasComposer: false, visibilityState: 'visible', hidden: false });
        }
    };

    // =========================================================================
    // NATURAL INTERACTION PRIMITIVES (v1.2.0 — Cancellable, Kotlin-paced)
    // =========================================================================

    window.__agentPointerPos = {
        x: Math.round((window.innerWidth || 360) * 0.5),
        y: Math.round((window.innerHeight || 720) * 0.5)
    };

    function dispatchKeyEventsForChar(el, ch) {
        // Never synthesize a real Enter for '\n' inside typed text: chat-style
        // inputs would submit a partial message. Shift+Enter = newline semantics.
        const isNewline = ch === '\n';
        const keyCode = isNewline ? 13 : ch.charCodeAt(0);
        const keyName = isNewline ? 'Enter' : ch;
        const codeName = isNewline ? 'Enter' : (ch === ' ' ? 'Space' : '');
        const opts = {
            key: keyName,
            code: codeName,
            keyCode: keyCode,
            which: keyCode,
            charCode: keyCode,
            shiftKey: isNewline,
            bubbles: true,
            cancelable: true
        };
        el.dispatchEvent(new KeyboardEvent('keydown', opts));
        el.dispatchEvent(new KeyboardEvent('keypress', opts));
    }

    function dispatchKeyUpForChar(el, ch) {
        const keyCode = ch === '\n' ? 13 : ch.charCodeAt(0);
        const keyName = ch === '\n' ? 'Enter' : ch;
        const codeName = ch === '\n' ? 'Enter' : (ch === ' ' ? 'Space' : '');
        el.dispatchEvent(new KeyboardEvent('keyup', {
            key: keyName,
            code: codeName,
            keyCode: keyCode,
            which: keyCode,
            bubbles: true,
            cancelable: true
        }));
    }

    window.__agentClickPrepare = function(elementId) {
        try {
            const el = findElementById(elementId);
            if (!el) return JSON.stringify({ ok: false, message: 'Element #' + elementId + ' not found' });
            el.scrollIntoView({ behavior: 'smooth', block: 'center', inline: 'nearest' });
            const lbl = getAccessibleLabel(el) || el.tagName;
            const pos = window.__agentPointerPos || { x: (window.innerWidth || 360) / 2, y: (window.innerHeight || 720) / 2 };
            return JSON.stringify({
                ok: true,
                label: lbl.slice(0, 45),
                startX: Math.round(pos.x),
                startY: Math.round(pos.y)
            });
        } catch (err) {
            return JSON.stringify({ ok: false, message: 'Click prepare error: ' + String(err) });
        }
    };

    window.__agentGetElementCenter = function(elementId) {
        try {
            const el = findElementById(elementId);
            if (!el) return JSON.stringify({ ok: false, message: 'Element #' + elementId + ' gone after scroll' });
            const r = el.getBoundingClientRect();
            const lbl = getAccessibleLabel(el) || el.tagName;
            // Subtle offset inside inner 50% of element rather than dead mathematical center
            const ox = (Math.random() - 0.5) * Math.min(12, r.width * 0.28);
            const oy = (Math.random() - 0.5) * Math.min(8, r.height * 0.28);
            return JSON.stringify({
                ok: true,
                x: Math.round(r.left + r.width / 2 + ox),
                y: Math.round(r.top + r.height / 2 + oy),
                width: Math.round(r.width),
                height: Math.round(r.height),
                label: lbl.slice(0, 45)
            });
        } catch (err) {
            return JSON.stringify({ ok: false, message: String(err) });
        }
    };

    window.__agentPointerMove = function(x, y, elementId, isTarget) {
        try {
            window.__agentPointerPos = { x: x, y: y };
            const el = isTarget ? findElementById(elementId) : (document.elementFromPoint(x, y) || document.body);
            if (!el) return 'true';
            const win = (el.ownerDocument && el.ownerDocument.defaultView) || window;
            const opts = { bubbles: true, cancelable: true, view: win, clientX: x, clientY: y, pointerType: 'mouse' };
            el.dispatchEvent(new PointerEvent('pointermove', opts));
            el.dispatchEvent(new MouseEvent('mousemove', opts));
            if (isTarget) {
                el.dispatchEvent(new PointerEvent('pointerover', opts));
                el.dispatchEvent(new MouseEvent('mouseover', opts));
                el.dispatchEvent(new MouseEvent('mouseenter', Object.assign({}, opts, { bubbles: false })));
            }
            return 'true';
        } catch (e) {
            return 'false';
        }
    };

    window.__agentClickDown = function(elementId, x, y) {
        try {
            const el = findElementById(elementId);
            if (!el) return JSON.stringify({ ok: false, message: 'Element #' + elementId + ' not found' });
            const lbl = getAccessibleLabel(el) || el.tagName;
            showHighlight(el, 'Click: ' + lbl);
            el.focus && el.focus();
            const win = (el.ownerDocument && el.ownerDocument.defaultView) || window;
            const opts = { bubbles: true, cancelable: true, view: win, clientX: x, clientY: y, button: 0, buttons: 1 };
            el.dispatchEvent(new PointerEvent('pointerdown', opts));
            el.dispatchEvent(new MouseEvent('mousedown', opts));
            return JSON.stringify({ ok: true, message: lbl.slice(0, 40) });
        } catch (err) {
            return JSON.stringify({ ok: false, message: String(err) });
        }
    };

    window.__agentClickUp = function(elementId, x, y) {
        try {
            const el = findElementById(elementId);
            if (!el) return JSON.stringify({ ok: false, message: 'Element #' + elementId + ' not found' });
            const lbl = getAccessibleLabel(el) || el.tagName;
            window.__agentPointerPos = { x: x, y: y };
            const win = (el.ownerDocument && el.ownerDocument.defaultView) || window;
            const opts = { bubbles: true, cancelable: true, view: win, clientX: x, clientY: y, button: 0, buttons: 0 };
            el.dispatchEvent(new PointerEvent('pointerup', opts));
            el.dispatchEvent(new MouseEvent('mouseup', opts));
            el.click();
            return JSON.stringify({ ok: true, message: 'Clicked "' + lbl.slice(0, 40) + '"' });
        } catch (err) {
            return JSON.stringify({ ok: false, message: String(err) });
        }
    };

    window.__agentTypePrepare = function(elementId) {
        try {
            const el = findElementById(elementId);
            if (!el) return JSON.stringify({ ok: false, message: 'Input #' + elementId + ' not found' });
            el.scrollIntoView({ behavior: 'smooth', block: 'center', inline: 'nearest' });
            const lbl = getAccessibleLabel(el) || 'field';
            showHighlight(el, 'Typing…');
            el.focus && el.focus();
            el.click && el.click();
            // Clear existing text cleanly so chunk appends start fresh
            setNativeValue(el, '');
            return JSON.stringify({
                ok: true,
                label: lbl.slice(0, 40),
                isContentEditable: Boolean(el.isContentEditable)
            });
        } catch (err) {
            return JSON.stringify({ ok: false, message: String(err) });
        }
    };

    window.__agentTypeChunk = function(elementId, chunk) {
        try {
            const el = findElementById(elementId);
            if (!el) return JSON.stringify({ ok: false, message: 'Input #' + elementId + ' disconnected' });
            const text = String(chunk || '');
            if (!text) return JSON.stringify({ ok: true });

            const win = (el.ownerDocument && el.ownerDocument.defaultView) || window;
            const doc = el.ownerDocument || document;
            el.focus && el.focus();

            // Dispatch keydown/keypress for first char in chunk (or each char if small)
            const firstChar = text[0];
            dispatchKeyEventsForChar(el, firstChar);

            if (el.isContentEditable) {
                let inserted = false;
                try {
                    if (doc.execCommand) {
                        inserted = doc.execCommand('insertText', false, text);
                    }
                } catch (e) {}
                if (!inserted) {
                    el.innerText = (el.innerText || '') + text;
                }
                el.dispatchEvent(new InputEvent('input', { bubbles: true, data: text, inputType: 'insertText' }));
            } else {
                const prevVal = String(el.value || '');
                const nextVal = prevVal + text;
                const tag = el.tagName.toLowerCase();
                const proto = tag === 'textarea'
                    ? win.HTMLTextAreaElement.prototype
                    : win.HTMLInputElement.prototype;
                const descriptor = Object.getOwnPropertyDescriptor(proto, 'value');
                if (descriptor && descriptor.set) {
                    descriptor.set.call(el, nextVal);
                } else {
                    el.value = nextVal;
                }
                if (el._valueTracker) {
                    try { el._valueTracker.setValue(prevVal); } catch (e) {}
                }
                try {
                    if (typeof el.setSelectionRange === 'function') {
                        el.setSelectionRange(nextVal.length, nextVal.length);
                    }
                } catch (e) {}
                el.dispatchEvent(new InputEvent('input', { bubbles: true, data: text, inputType: 'insertText' }));
            }

            dispatchKeyUpForChar(el, text[text.length - 1]);
            return JSON.stringify({ ok: true });
        } catch (err) {
            return JSON.stringify({ ok: false, message: String(err) });
        }
    };

    window.__agentTypeFinish = function(elementId, pressEnter) {
        try {
            const el = findElementById(elementId);
            if (!el) return JSON.stringify({ ok: false, message: 'Input #' + elementId + ' not found' });
            const lbl = getAccessibleLabel(el) || 'field';
            el.dispatchEvent(new Event('change', { bubbles: true }));
            if (pressEnter) {
                const evOpts = { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true };
                el.dispatchEvent(new KeyboardEvent('keydown', evOpts));
                el.dispatchEvent(new KeyboardEvent('keypress', evOpts));
                el.dispatchEvent(new KeyboardEvent('keyup', evOpts));
                if (el.form) {
                    try {
                        if (el.form.requestSubmit) el.form.requestSubmit();
                        else el.form.submit();
                    } catch (e) {}
                }
            }
            return JSON.stringify({ ok: true, message: 'Typed into "' + lbl.slice(0, 35) + '"' });
        } catch (err) {
            return JSON.stringify({ ok: false, message: String(err) });
        }
    };

    window.__agentScrollInfo = function() {
        return JSON.stringify({
            vh: window.innerHeight || 700,
            vw: window.innerWidth || 360,
            scrollY: Math.round(window.scrollY || document.documentElement.scrollTop || 0),
            scrollHeight: Math.round(document.documentElement.scrollHeight || 0)
        });
    };

    window.__agentScrollStep = function(dx, dy) {
        try {
            window.scrollBy({ left: dx, top: dy, behavior: 'smooth' });
            return 'true';
        } catch (e) {
            window.scrollBy(dx, dy);
            return 'true';
        }
    };

})();
