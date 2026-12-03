(function (mode) {
    'use strict';

    const origin = document.location.origin;
    const labels = new Set(['输出PDF', '导出PDF', '导出课表', '下载课表']);

    function visible(node) {
        if (!node.getClientRects().length) return false;
        for (let parent = node; parent; parent = parent.parentElement) {
            const style = parent.ownerDocument.defaultView.getComputedStyle(parent);
            if (parent.hidden || parent.getAttribute('aria-hidden') === 'true'
                || style.display === 'none' || style.visibility === 'hidden' || style.opacity === '0') return false;
        }
        return true;
    }

    function scan(doc, depth) {
        if (!doc || depth > 2 || doc.location.origin !== origin) return '';
        if (Array.from(doc.querySelectorAll('input[type="password"]')).some(visible)) return '';
        const path = doc.location.pathname;
        if (path.includes('/jwglxt/kbcx/') || /个人课表|我的课表|学生课表/.test(doc.title)) {
            let list = null;
            let exportButton = null;
            for (const node of doc.querySelectorAll('button, a, input[type="button"], [role="button"], [role="tab"]')) {
                if (!visible(node) || node.disabled || node.getAttribute('aria-disabled') === 'true') continue;
                const label = (node.innerText || node.value || node.getAttribute('aria-label') || '').replace(/\s+/g, '').toUpperCase();
                if (label === '列表') list = node;
                if (labels.has(label)) exportButton = node;
            }
            const listPanel = doc.querySelector('#kblist_table');
            const listReady = (listPanel && visible(listPanel) && listPanel.rows?.length > 1) ||
                (list && list.matches('.active, .btn-primary, [aria-selected="true"], [aria-pressed="true"]'));
            if (mode === 'switch' && list && !listReady) {
                list.click();
                return 'list';
            }
            if (mode === 'wait' && !listReady) return 'list';
            if (exportButton) {
                exportButton.click();
                return 'export';
            }
        }
        for (const frame of Array.from(doc.querySelectorAll('iframe, frame')).slice(0, 12)) {
            if (!visible(frame)) continue;
            const result = scan(frame.contentDocument, depth + 1);
            if (result) return result;
        }
        return '';
    }

    return scan(document, 0);
})

