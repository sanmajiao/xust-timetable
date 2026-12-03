(function (phase, campusFlow) {
    'use strict';

    const { hostname, pathname } = location;
    const portalPath = '/app.php/portal_v3/home';
    const path = pathname.replace(/\/$/, '');
    const webVpn = location.origin === 'https://webvpn.xust.edu.cn';
    const teaching = (hostname === 'jwsso.xust.edu.cn' && path === portalPath)
        || (webVpn && path.startsWith('/webvpn/') && path.endsWith(portalPath));
    const campus = campusFlow && (webVpn || location.origin === 'https://ywtb.xust.edu.cn')
        && !path.startsWith('/rump_frontend/login') && !path.includes('/authserver/');
    if (!teaching && !campus) return 'unavailable';

    function visible(element) {
        return element.getClientRects().length !== 0 && getComputedStyle(element).visibility === 'visible';
    }

    if (Array.from(document.querySelectorAll('input[type="password"]')).some(visible)) return 'unavailable';

    const controls = 'a,button,[role="button"],[role="tab"],li,div,span,p,h1,h2,h3,h4,strong,uni-view,uni-text,uni-button,uni-navigator';
    const label = (element) => element.textContent.replace(/\s+/g, ' ').trim();
    function find(root, name) {
        const matches = typeof name === 'string' ? value => value === name : value => name.test(value);
        return Array.from(root.querySelectorAll(controls)).find(element =>
            matches(label(element)) && visible(element)
            && !Array.from(element.children).some(child => matches(label(child)) && child.matches(controls) && visible(child))
            && !element.closest('[disabled], [aria-disabled="true"], [inert]'));
    }

    function action(element, step) {
        if (phase === step) return 'waiting';
        if (phase !== 'open-' + step) return 'ready-' + step;
        const target = element.closest('a,button,[role="button"],[role="tab"]') || element;
        target.scrollIntoView({block: 'nearest', inline: 'nearest'});
        target.click();
        return 'done-' + step;
    }

    if (find(document, /^没有权限访问或不在服务时段[。！]?$/)) return 'denied';

    if (teaching) {
        const directOpen = find(document, '直接打开');
        if (directOpen) {
            let panel = directOpen.parentElement;
            while (panel && panel !== document.body) {
                const text = label(panel);
                if (text.length > 1200 || /综合搜索|最新推荐/.test(text)) break;
                if (find(panel, '课程表') && find(panel, '基本信息')) return action(directOpen, 'terminal');
                panel = panel.parentElement;
            }
        }
        if (phase !== 'card') {
            const card = find(document, '课程表');
            if (card) return action(card, 'card');
        }
        if (phase === 'start' || phase === 'open-tab') {
            const tab = find(document, '教务应用');
            if (tab) return action(tab, 'tab');
        }
        return 'waiting';
    }

    // Follow the school portals' visible actions in the existing authenticated WebView.
    const student = find(document, '学生');
    const timetable = find(document, /^A\s*[-－–]\s*学生课表$/);
    if (student && timetable) {
        if (!['student', 'open-terminal', 'terminal'].includes(phase)) return action(student, 'student');
        return action(timetable, 'terminal');
    }

    const hall = find(document, '教务一站式服务大厅');
    if (hall) {
        const launch = find(document, '立即办理');
        if (launch) return action(launch, 'hall');
        if (find(document, '业务直通车')) return action(hall, 'service');
    }

    if (webVpn && find(document, '校内资源')) {
        const station = find(document, /^网上综合服务大厅(?:\s*[－—-]\s*西科.{0,18})?$/);
        if (station) return action(station, 'station');
    }
    return 'waiting';
})
