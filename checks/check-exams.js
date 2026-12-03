const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const {chromium} = require('playwright-core');

const script = fs.readFileSync(path.join(__dirname, '../app/src/main/assets/portal-exam.js'), 'utf8');
const portal = 'http://jwsso.xust.edu.cn';
const academic = 'http://59.74.174.150';
const home = '/jwglxt/xtgl/index_initMenu.html';
const search = '/jwglxt/kwgl/kscx.html';
const mobile = '/jwglxt/xtgl/mobile.html';
const table = '<table><tr><th>课程名称</th><th>考试时间</th><th>考试地点</th><th>座位号</th><th>学号</th></tr>'
    + '<tr><td>模拟考试</td><td>第17周 2026-12-22 09:30-11:30</td><td>考场 A</td><td>03</td><td>不应导出</td></tr></table>';

async function run() {
    const browser = await chromium.launch({executablePath: process.env.XUST_QA_BROWSER});
    try {
        const page = await browser.newPage();
        const fixtures = {
            '/app.php/portal_v3/home/': '<button onclick="modal.hidden=false">教务系统</button>'
                + '<section id="modal" hidden><b>基本信息</b><h3>教务系统</h3>'
                + '<p>学生成绩及教务服务</p><a href="' + academic + home + '">直接打开</a></section>',
            '/auth/oauth/login': '<input type="password"><button onclick="window.shouldNotClick=1">教务系统</button>',
            [home]: '<button onclick="exam.hidden=false">信息查询</button>'
                + '<a id="exam" hidden href="' + search + '">考试信息查询</a>',
            [mobile]: '<button id="launch" onclick="document.getElementById(\'navigation\').hidden=false">打开教务系统</button>'
                + '<nav id="navigation" hidden><button role="tab" aria-selected="false" onclick="this.setAttribute(\'aria-selected\',\'true\'); panel.hidden=false">考试</button></nav>'
                + '<section id="panel" hidden><button onclick="rows.hidden=false">查找</button>'
                + '<div id="rows" hidden>' + table + '</div></section>',
            [search]: '<h1>考试信息查询</h1><button onclick="rows.hidden=false">查询</button>'
                + '<section id="rows" hidden>' + table + '</section>'
                + '<script>Array.prototype.filter=()=>{throw Error("overridden")}</script>',
            '/jwglxt/kwgl/paged.html': table + '<button class="ui-pg-button" id="next_page">下一页</button>',
            '/jwglxt/kwgl/split.html': '<table><tr><th>课程</th><th>考试日期</th><th>开始时间</th><th>结束时间</th></tr>'
                + '<tr><td>模拟考试 B</td><td>2026年12月24日</td><td>14:00</td><td>16:00</td></tr></table>',
            '/jwglxt/xtgl/other.html': table
        };
        await page.route('**/*', route => route.fulfill({
            contentType: 'text/html; charset=utf-8', body: fixtures[new URL(route.request().url()).pathname] || ''
        }));
        const step = click => page.evaluate(([source, pressed]) => (0, eval)(source)(pressed), [script, click]);
        const press = async () => {
            assert.equal(await step(false), 'ready');
            await step(true);
        };
        await page.goto(portal + '/auth/oauth/login');
        assert.equal(await step(true), 'search');
        assert.equal(await page.evaluate(() => Boolean(window.shouldNotClick)), false);
        await page.goto(portal + '/app.php/portal_v3/home/');
        await press();
        await press();
        await page.waitForURL(academic + home);
        await press();
        await press();
        await page.waitForURL(academic + search);
        await press();
        assert.deepEqual(await step(false), [['模拟考试', '第17周 2026-12-22 09:30-11:30', '考场 A', '03']]);
        await page.goto(academic + mobile);
        await press();
        assert.equal(await page.locator('#navigation').isVisible(), true);
        await press();
        assert.equal(await page.getByRole('tab', {name:'考试'}).getAttribute('aria-selected'), 'true');
        await press();
        assert.deepEqual(await step(false), [['模拟考试', '第17周 2026-12-22 09:30-11:30', '考场 A', '03']]);
        await page.goto(academic + '/jwglxt/kwgl/paged.html');
        assert.equal(await step(false), 'partial');
        await page.goto(academic + '/jwglxt/kwgl/split.html');
        assert.deepEqual(await step(false), [['模拟考试 B', '2026年12月24日 14:00-16:00', '', '']]);
        await page.goto(academic + '/jwglxt/xtgl/other.html');
        assert.equal(await step(false), 'search');
        console.log('PASS authentication page, exam menu navigation, date and room extraction, pagination and scope');
    } finally {
        await browser.close();
    }
}
run().catch(error => { console.error(error); process.exitCode = 1; });

