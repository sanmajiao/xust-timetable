// Synthetic DOM fixtures; all requests are fulfilled locally by Playwright.
const path = require('node:path');
const { chromium } = require('playwright-core');
const { readFileSync } = require('node:fs');
const exportScript = readFileSync(path.join(__dirname, '../app/src/main/assets/portal-export.js'), 'utf8');
const shortcutScript = readFileSync(path.join(__dirname, '../app/src/main/assets/portal-shortcut.js'), 'utf8');

const checks = async (page) => {
    const course = '<div class="timetable_con"><b>模拟高数</b><p>1-8周(单)</p><p><span class="glyphicon glyphicon-user"></span>王老师</p><p><span class="glyphicon glyphicon-map-marker"></span>实验楼201</p></div>';
    const grid = `<h1>2026-2027学年第一学期</h1><table>
        <tr><th>时段</th><th>节次</th><th>星期一</th><th>星期二</th><th>星期三</th><th>星期四</th><th>星期五</th><th>星期六</th><th>星期日</th></tr>
        <tr><th rowspan="2">上午</th><th>第1节</th><td rowspan="2">${course}<div class="timetable_con" hidden>隐藏内容</div></td><td></td><td></td><td></td><td></td><td></td><td>模拟英语<br>2-6周(双)<br>1节<br>教室：东楼403</td></tr>
        <tr><th>第2节</th><td></td><td></td><td></td><td></td><td></td><td></td></tr>
        <tr hidden><th>第三节</th><td>隐藏课程<br>1-8周</td></tr>
    </table>`;
    const list = `<select id="xnm"><option value="2025">2025–2026</option></select>
        <select id="xqm"><option value="12">第二学期</option></select>
        <table><tr><th>学号</th><th>课程名称</th><th>星期几</th><th>上课节次</th><th>上课周次</th><th>任课教师</th><th>教室</th><th>上课校区</th></tr>
        <tr><td>只用于检查字段筛选的学号</td><td>模拟物理</td><td>星期 三</td><td>3～4</td><td>2-16周(双)</td><td>模拟老师</td><td>A102</td><td>模拟校区</td></tr></table>`;
    const threeColumnList = `<select id="xn"><option value="2025-2026">2025-2026</option></select>
        <select id="xq"><option value="2">第二学期</option></select>
        <table id="kblist_table"><tr><th colspan="3">2026-2027学年第1学期</th></tr>
        <tr><th>星期</th><th>节次</th><th>课表信息</th></tr>
        <tr><td colspan="3">星期一</td></tr>
        <tr><td rowspan="2">3-4</td><td colspan="2"><div class="timetable_con"><b>合成课程甲</b>
        <span><i class="glyphicon glyphicon-calendar"></i>周次：1-15周(单)<i class="glyphicon glyphicon-map-marker"></i>教室：M102
        <i class="glyphicon glyphicon-user"></i>任课教师：合成教师<i class="glyphicon glyphicon-home"></i>排除班级名称</span></div></td></tr>
        <tr><td colspan="2"><div class="timetable_con"><b>合成课程乙</b>
        <span><i class="glyphicon glyphicon-calendar"></i>2-16周(双)<i class="glyphicon glyphicon-map-marker"></i>M103
        <i class="glyphicon glyphicon-user"></i>合成教师</span></div></td></tr>
        <tr><td colspan="3">星期五</td></tr>
        <tr><td>9-10</td><td colspan="2">合成课程丙<br>1-16周</td></tr></table>`;
    const narrowCard = (name, weeks, room, withIcons = true) => {
        const icon = kind => withIcons ? '<i class="glyphicon glyphicon-' + kind + '"></i>' : '';
        return '<div class="timetable_con"><strong>' + name + '</strong><div>'
            + icon('calendar') + '周数：' + weeks + ' ' + icon('map-marker') + '上课地点：' + room
            + ' ' + icon('user') + '任课教师：模拟教师 ' + icon('home') + '教学班：模拟班号</div></div>';
    };
    const narrowStyle = '<meta name="viewport" content="width=device-width, initial-scale=1">'
        + '<style>table { width: 100%; table-layout: fixed } td, th { overflow-wrap: anywhere; }</style>';
    const narrowList = narrowStyle + `<button class="btn-primary">列表</button>
        <table id="kblist_table"><tr><th colspan="3">2026-2027学年第1学期</th></tr>
        <tr><th style="width:34px">星期</th><th style="width:28px">节<br>次</th><th>课表信息</th></tr>
        <tr><td rowspan="3">星<br>期<br>一</td><td>3-<br>4</td><td>${narrowCard('测试语言理论', '1-16周', 'B-512')}</td></tr>
        <tr><td rowspan="2">5-<br>6</td><td>${narrowCard('测试语言实验', '1-<br>15周(单)', 'B-2-<br>601')}</td></tr>
        <tr><td>${narrowCard('测试离散课', '2-16周(双)', 'B-3-<br>304', false)}</td></tr>
        <tr><td>星<br>期<br>二</td><td>1-<br>2</td><td>${narrowCard('测试物理课', '1-16周', 'B-211')}</td></tr>
        </table>`;
    const narrowGrid = narrowStyle + `<button class="btn-primary">表格</button><table id="kbgrid_table_1">
        <tr><th>时<br>段</th><th>节<br>次</th>${[...'一二三四五六日'].map(day => '<th>星<br>期<br>' + day + '</th>').join('')}</tr>
        <tr><th rowspan="2">上午</th><th>1</th><td></td><td></td><td rowspan="2">${narrowCard('测试组合课', '1-16周', 'C-2-<br>212')}</td><td></td><td></td><td></td><td></td></tr>
        <tr><th>2</th><td></td><td></td><td></td><td></td><td></td><td></td></tr>
    </table>`;
    const origin = 'https://jwsso.xust.edu.cn';
    const webVpn = 'https://webvpn.xust.edu.cn';
    const directOrigin = 'http://59.74.174.150';
    const directPath = '/jwglxt/kbcx/xskbcx_cxXskbcxIndex.html';
    const portalPath = '/app.php/portal_v3/home/';
    const portalPage = `<button onclick="document.querySelector('#cards').hidden = false">
        <span>教务应用</span></button>
        <div id="cards" hidden>
            <button id="teacher">教师课表查询</button>
            <div role="button" onclick="document.querySelector('#details').hidden = false">
                <h3>课程表</h3><p>课程表</p>
            </div>
        </div>
        <section id="details" hidden><header><h2>课程表</h2>
            <button id="mobile">移动端打开</button>
            <button onclick="window.open('${directOrigin}${directPath}', '_blank')">直接打开</button>
        </header><p>基本信息</p></section>
        <script>for (const id of ['mobile','teacher']) {
            document.getElementById(id).onclick = () => document.body.dataset.otherClicked = id;
        }</script>`;
    await page.route('**/*', async route => {
        const url = new URL(route.request().url());
        if (url.pathname === '/extractor.js') {
            return route.fulfill({path: path.join(__dirname, '../app/src/main/assets/portal-extractor.js'), contentType: 'application/javascript; charset=utf-8'});
        }
        if (url.pathname === '/fixture-export') {
            return route.fulfill({
                headers: {'Content-Disposition': 'attachment; filename="fixture.pdf"'},
                contentType: 'application/pdf', body: '%PDF-Fixture'
            });
        }
        const fixtures = {
            [portalPath]: portalPage,
            ['/webvpn/fixture/origin' + portalPath]: portalPage,
            '/rump_frontend/fixture/': '<h2>校内资源</h2><a href="/webvpn/fixture/station">网上综合服务大厅-西科 E 站</a>',
            '/webvpn/fixture/station': 
                '<h2>业务直通车</h2><button onclick="document.querySelector(\'#description\').hidden = false">教务一站式服务大厅</button>'
                + '<section id="description" hidden><h2>教务一站式服务大厅</h2><a href="/webvpn/fixture/hall">立即办理</a></section>',
            '/webvpn/fixture/hall': `<h1>教务一站式服务大厅</h1><button onclick="document.querySelector('#student-course').style.marginLeft = '0'">学生</button>
                <a id="student-course" style="margin-left:1500px" href="/webvpn/fixture/denied">A-学生课表</a>
                <button onclick="document.body.dataset.wrong = 'teacher'">A-教师课表</button>`,
            '/webvpn/fixture/denied': '<p>没有权限访问或不在服务时段</p>',
            [directPath]: grid, '/jwglxt/kbcx/three-column': threeColumnList, '/jwglxt/kbcx/list': list,
            '/jwglxt/kbcx/narrow-list': narrowList, '/jwglxt/kbcx/narrow-grid': narrowGrid,
            '/jwglxt/kbcx/coexisting': '<button class="btn-primary">表格</button><button onclick="this.classList.add(\'btn-primary\')">列表</button>'
                + '<a href="/fixture-export" download="fixture.pdf">输出PDF</a>' + grid + threeColumnList,
            '/jwglxt/kbcx/export-toggle': '<button id="show-list" onclick="this.classList.add(\'btn-primary\');">列表</button>'
                + '<a href="/fixture-export" download="fixture.pdf">输出 PDF</a>',
            '/jwglxt/xtgl/login_slogin.html': '<input type="password">' + grid,
            ['/webvpn/fixture/origin' + directPath]: grid,
            '/webvpn/fixture/origin/home': grid,
            '/webvpn/fixture/origin/personal': '<h2>个人课表</h2>' + grid,
            '/webvpn/fixture/origin/login': '<input type="password"><h2>个人课表</h2>' + grid,
            '/webvpn/fixture/origin/authserver/login': '<h2>个人课表</h2>' + grid,
            '/rump_frontend/login/': '<h2>个人课表</h2>' + grid,
            '/grid': grid, '/list': list, '/login': '<input type="password" value="mock-only">' + grid,
            '/nested': '<iframe src="' + directPath + '"></iframe>', '/cross': '<iframe src="https://other.invalid/grid"></iframe>',
            '/personal': '<h2>学生课表查询</h2>' + grid
        };
        return route.fulfill({contentType: 'text/html; charset=utf-8', body: '<!doctype html>' + (fixtures[url.pathname] || '')});
    });
    async function read(url) {
        await page.goto(url);
        return page.evaluate(async () => (0, eval)(await (await fetch('/extractor.js')).text())(false));
    }
    function assert(condition, message) { if (!condition) throw new Error(message); }
    const both = await read(directOrigin + '/jwglxt/kbcx/coexisting');
    assert(both.length === 2 && both[0].rank > both[1].rank && both[0].rows[1][1].includes('模拟高数'),
        'selected grid wins over a concurrently rendered list');
    await page.goto(directOrigin + '/jwglxt/kbcx/export-toggle');
    assert(await page.evaluate(script => (0, eval)(script)('switch'), exportScript) === 'list',
        'fallback switches to list before export');
    const downloading = page.waitForEvent('download');
    assert(await page.evaluate(script => (0, eval)(script)('wait'), exportScript) === 'export',
        'fallback triggers the school export button');
    assert((await downloading).suggestedFilename() === 'fixture.pdf', 'export produces a browser download');
    const rows = await read(origin + directPath);
    assert(rows.length === 1 && rows[0].term === '2026-1', 'grid recognition or heading term: ' + JSON.stringify(rows));
    assert(rows[0].rows[1][1].includes('1-2节') && rows[0].rows[1][1].includes('教师：王老师') && rows[0].rows[1][1].includes('教室：实验楼201'), 'rowspan or icon metadata: ' + JSON.stringify(rows));
    assert(rows[0].rows[1][7].includes('模拟英语') && !JSON.stringify(rows).includes('隐藏'), 'Sunday or hidden content');
    const listRows = await read(origin + '/jwglxt/kbcx/list');
    assert(listRows.length === 1 && listRows[0].term === '2025-2', 'list or select term');
    assert(JSON.stringify(listRows[0].rows[1]) === JSON.stringify(['模拟物理','3','3~4','A102','模拟老师','模拟校区','2-16周(双)']), 'normalized fields or extraneous data: ' + JSON.stringify(listRows));
    const combined = await read(directOrigin + '/jwglxt/kbcx/three-column');
    assert(combined.length === 1 && combined[0].term === '2026-1', 'three-column list uses the displayed term');
    assert(combined[0].rows.length === 4 && combined[0].rows[1][1].includes('3-4节')
        && combined[0].rows[2][1].includes('2-16周(双)') && combined[0].rows[3][5].includes('9-10节'),
        'grouped date, merged periods and parity import');
    assert(combined[0].rows[1][1].includes('教室：M102') && combined[0].rows[2][1].includes('教师：合成教师')
        && !JSON.stringify(combined).includes('排除班级名称'), 'inline icon metadata without roster data');
    await page.setViewportSize({width: 360, height: 740});
    const phoneList = await read(directOrigin + '/jwglxt/kbcx/narrow-list');
    assert(phoneList.length === 1 && phoneList[0].rows.length === 5 && phoneList[0].skipped === 0,
        'phone list: all rows have their day and period');
    const mobileRows = phoneList[0].rows;
    assert(mobileRows[1][1].includes('3-4节') && mobileRows[2][1].includes('5-6节')
        && mobileRows[2][1].includes('1-15周(单)') && mobileRows[2][1].includes('教室：B-2-601')
        && mobileRows[3][1].includes('5-6节') && mobileRows[3][1].includes('2-16周(双)')
        && mobileRows[3][1].includes('教室：B-3-304') && mobileRows[4][2].includes('1-2节')
        && !JSON.stringify(phoneList).includes('模拟班号'), 'phone list: wrapped data, shared periods, and course-only fields');
    const phoneGrid = await read(directOrigin + '/jwglxt/kbcx/narrow-grid');
    assert(phoneGrid.length === 1 && phoneGrid[0].rows[1][3].includes('1-2节')
        && phoneGrid[0].rows[1][3].includes('教室：C-2-212'), 'phone grid: wrapped weekdays and merged period cells');
    if (process.env.XUST_QA_PAYLOAD) {
        require('node:fs').writeFileSync(process.env.XUST_QA_PAYLOAD, JSON.stringify([phoneList[0], phoneGrid[0]]));
    }
    assert((await read(origin + '/login')).length === 0, 'visible login page must not be read');
    assert((await read(origin + '/nested')).length === 1, 'same-origin iframe');
    assert((await read(origin + '/cross')).length === 0, 'cross-origin iframe');
    assert((await read('https://other.invalid/grid')).length === 0, 'untrusted top-level origin');
    assert((await read('https://portal-fixture.xust.edu.cn/grid')).length === 0, 'unrelated institutional page');
    assert((await read('https://portal-fixture.xust.edu.cn/personal')).length === 1, 'timetable heading on institutional host');
    assert((await read('https://ids.xust.edu.cn/personal')).length === 0, 'identity-provider host');
    assert((await read(directOrigin + directPath + '?gnmkdm=N2151&layout=default')).length === 1, 'verified direct timetable path');
    assert((await read(directOrigin + '/jwglxt/xtgl/login_slogin.html')).length === 0, 'direct login is never extracted');
    assert((await read(directOrigin + '/personal')).length === 0, 'other direct host paths are not extracted');
    assert((await read('http://other.invalid' + directPath)).length === 0, 'unapproved cleartext origin');
    assert((await read('http://jwsso.xust.edu.cn' + directPath)).length === 0, 'old HTTP gateway is not read');
    assert((await read(webVpn + '/webvpn/fixture/origin' + directPath)).length === 1, 'WebVPN timetable path');
    assert((await read(webVpn + '/webvpn/fixture/origin/personal')).length === 1, 'WebVPN personal timetable heading');
    assert((await read(webVpn + '/webvpn/fixture/origin/home')).length === 0, 'other WebVPN resources are not read');
    assert((await read(webVpn + '/webvpn/fixture/origin/login')).length === 0, 'WebVPN proxied sign-in is not read');
    assert((await read(webVpn + '/rump_frontend/login/')).length === 0, 'WebVPN sign-in route is not read');
    assert((await read(webVpn + '/webvpn/fixture/origin/authserver/login')).length === 0, 'proxied CAS is not read even without a password field');
    async function shortcut(phase, campus = false) {
        return page.evaluate(({script, phase, campus}) => (0, eval)(script)(phase, campus),
            {script: shortcutScript, phase, campus});
    }
    async function takeAction(phase, step, campus) {
        assert(await shortcut(phase, campus) === 'ready-' + step, 'find the school control: ' + step);
        assert(await shortcut('open-' + step, campus) === 'done-' + step, 'activate the school control: ' + step);
    }
    await page.goto(webVpn + '/rump_frontend/fixture/');
    await takeAction('start', 'station', true);
    await page.waitForURL('**/fixture/station');
    await takeAction('start', 'service', true);
    await takeAction('service', 'hall', true);
    await page.waitForURL('**/fixture/hall');
    await takeAction('start', 'student', true);
    await takeAction('student', 'terminal', true);
    await page.waitForURL('**/fixture/denied');
    assert(await shortcut('start', true) === 'denied', 'school denial is preserved');
    await page.goto(webVpn + '/rump_frontend/login/');
    assert(await shortcut('start', true) === 'unavailable', 'keep the WebVPN sign-in page untouched');
    for (const url of [origin + portalPath, 'http://jwsso.xust.edu.cn' + portalPath,
        webVpn + '/webvpn/fixture/origin' + portalPath]) {
        await page.goto(url);
        await takeAction('start', 'tab', false);
        await takeAction('tab', 'card', false);
        await page.evaluate(() => { window.open = url => { document.body.dataset.opened = url; }; });
        await takeAction('card', 'terminal', false);
        assert(await page.locator('body').getAttribute('data-opened') === directOrigin + directPath, 'school button chooses the personal timetable');
        assert(!await page.locator('body').getAttribute('data-other-clicked'), 'do not click mobile QR or teacher timetable');
    }
    await page.goto(webVpn + '/webvpn/fixture/denied');
    assert(!await page.evaluate(async () => (0, eval)(await (await fetch('/extractor.js')).text())(true)),
        'denial page does not enable import');
    await page.goto(webVpn + '/webvpn/fixture/origin' + directPath);
    assert(await page.evaluate(async () => (0, eval)(await (await fetch('/extractor.js')).text())(true)),
        'a rendered student timetable enables import');
    await page.goto('https://other.invalid' + portalPath);
    assert(await shortcut('start') === 'unavailable', 'never activate another host');
    await page.goto(origin + portalPath);
    await page.locator('body').evaluate(el => el.insertAdjacentHTML('afterbegin', '<input type="password">'));
    assert(await shortcut('start') === 'unavailable', 'never activate a login form');
    return 'PASS: school shortcut, popup target, login exclusion, WebVPN, direct timetable, and extraction privacy checks';
};

(async () => {
    const options = {headless: true};
    if (process.env.XUST_QA_BROWSER) options.executablePath = process.env.XUST_QA_BROWSER;
    const browser = await chromium.launch(options);
    try {
        console.log(await checks(await browser.newPage()));
    } finally {
        await browser.close();
    }
})().catch(error => {
    console.error(error);
    process.exitCode = 1;
});
