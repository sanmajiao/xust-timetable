(function (onlyCheck) {
    'use strict';

    // The official page supplies the session and renders the data. This reader
    // only inspects visible timetable cells when the user taps Import.
    const MAX_ROWS = 125;
    const MAX_COLUMNS = 25;
    const MAX_CELL = 1400;
    const MAX_RESULT = 160000;
    const DAYS = '一二三四五六日';
    const CARD = '.timetable_con, .timetable_con_list, .kbcontent, .course-card, .course-item';
    const WEEK = /\d[^\n]{0,35}周/;
    const PERIOD = /\d{1,2}(?:\s*[-~～至到—–－]\s*\d{1,2})?\s*节/;
    const WEEK_GROUP = String.raw`\d{1,2}(?:\s*[-~～至到—–－,，、]\s*\d{1,2})*\s*周(?:\s*[（(]\s*[单双]\s*周?\s*[）)]|\s*[单双]\s*周?)?`;
    const WEEK_VALUE = new RegExp(WEEK_GROUP + '(?:\\s*[,，、;；]\\s*' + WEEK_GROUP + ')*');
    const ROOM_LABEL = /^(?:上课教室|上课地点|上课场地|教学场地|教室|地点|场地)\s*[:：]\s*/;
    const TEACHER_LABEL = /^(?:授课教师|任课教师|教师|老师)\s*[:：]\s*/;

    // The school page supplies index-first callbacks for some array methods.
    function matching(items, predicate) {
        const matches = [];
        for (const item of items) if (predicate(item)) matches.push(item);
        return matches;
    }

    function any(items, predicate) {
        for (const item of items) if (predicate(item)) return true;
        return false;
    }

    function visible(element) {
        if (!element.getClientRects().length) return false;
        for (let parent = element; parent && parent.nodeType === 1; parent = parent.parentElement) {
            const style = parent.ownerDocument.defaultView.getComputedStyle(parent);
            if (parent.hidden || parent.getAttribute('aria-hidden') === 'true' || style.display === 'none' ||
                style.visibility === 'hidden' || style.visibility === 'collapse' || style.opacity === '0') return false;
        }
        return true;
    }

    function rendered(element) {
        if (!visible(element)) return '';
        return (element.innerText || '').replace(/[\u0000-\u0008\u000b\u000c\u000e-\u001f\u200b-\u200f\u202a-\u202e\u2066-\u2069]/g, '')
            .replace(/\u00a0/g, ' ').replace(/～/g, '~').trim();
    }

    function field(text) {
        return text.replace(/\s+/g, '').toLowerCase();
    }

    function weekday(text) {
        const match = field(text).match(/^(?:星期|周|礼拜)([一二三四五六日天1-7])$/);
        if (!match) return 0;
        if (/^[1-7]$/.test(match[1])) return Number(match[1]);
        return match[1] === '天' ? 7 : DAYS.indexOf(match[1]) + 1;
    }

    function rowPeriod(text) {
        const value = text.normalize('NFKC').replace(/\s+\d{1,2}:\d{2}.*$/s, '').replace(/\s+/g, '');
        const match = value.match(/^(?:第)?(\d{1,2}|十[一二三四五六]?|[一二三四五六七八九])(?:[-~～至到—–－](\d{1,2}))?节?$/);
        if (!match) return null;
        const ordinal = value => /^\d/.test(value) ? Number(value) :
            value[0] === '十' ? 10 + ('一二三四五六'.indexOf(value[1]) + 1) : '一二三四五六七八九'.indexOf(value) + 1;
        const first = ordinal(match[1]);
        const last = match[2] ? Number(match[2]) : first;
        return first >= 1 && last >= first && last <= 16 ? [first, last] : null;
    }

    function headings(doc) {
        return [doc.title, ...Array.from(doc.querySelectorAll('h1, h2, h3, caption, legend, [role="heading"]'))
            .slice(0, 24).map(rendered)];
    }

    function termFrom(doc, titles) {
        for (const heading of titles) {
            const match = (heading || '').match(/(20\d{2})\s*[-–—－至]\s*20\d{2}\s*(?:学年)?\s*[-–—－第]?\s*([12一二])(?:\s*学期|\b)/);
            if (match) return match[1] + '-' + (/^[1一]$/.test(match[2]) ? '1' : '2');
        }
        const year = doc.querySelector('select#xnm, select[name="xnm"], select#xn, select[name="xn"]');
        const term = doc.querySelector('select#xqm, select[name="xqm"], select#xq, select[name="xq"]');
        if (year && term) {
            const startYear = (year.value || '').match(/^(20\d{2})(?:\s*[-–—－]\s*20\d{2})?$/);
            const code = {'1': '1', '3': '1', '2': '2', '12': '2'}[term.value];
            if (startYear && code) return startYear[1] + '-' + code;
        }
        return '';
    }

    function tableMatrix(table) {
        const rows = matching(table.rows || table.querySelectorAll('[role="row"]'), visible);
        if (rows.length > MAX_ROWS) return [];
        const matrix = rows.map(() => []);
        for (let r = 0; r < rows.length; r++) {
            let column = 0;
            const cells = rows[r].cells || rows[r].querySelectorAll('[role="cell"], [role="gridcell"], [role="columnheader"], [role="rowheader"]');
            for (const cell of matching(cells, visible)) {
                while (matrix[r][column]) column++;
                const down = Math.max(1, Number(cell.getAttribute('aria-rowspan')) || cell.rowSpan || 1);
                const across = Math.max(1, Number(cell.getAttribute('aria-colspan')) || cell.colSpan || 1);
                if (column + across > MAX_COLUMNS) return [];
                const slot = {cell, row: r, column, down, across, text: rendered(cell)};
                for (let rr = r; rr < Math.min(r + down, rows.length); rr++) {
                    for (let cc = column; cc < column + across; cc++) {
                        matrix[rr][cc] = slot;
                    }
                }
                column += across;
            }
        }
        return matrix;
    }

    function listRows(matrix) {
        const fields = [
            ['课程名称', '课程', '课程名'],
            ['星期', '星期几', '上课星期'],
            ['节次', '上课节次'],
            ['教室', '上课教室', '上课地点', '地点', '场地', '教室名称'],
            ['教师', '授课教师', '任课教师', '老师'],
            ['校区', '上课校区'],
            ['周次', '周数', '上课周次', '上课周数', '教学周']
        ];
        for (let i = 0; i < Math.min(matrix.length, 12); i++) {
            const row = matrix[i];
            const indexes = fields.map(names => row.findIndex(slot => slot && names.includes(field(slot.text))));
            // Require the teaching-week column to distinguish a timetable from exam lists.
            if (any([0, 1, 2, 6], index => indexes[index] < 0)) continue;
            const rows = [fields.map(names => names[0])];
            let skipped = 0;
            for (const next of matrix.slice(i + 1)) {
                const cells = indexes.map(column => {
                    const slot = next[column];
                    return slot && slot.across === 1 ? slot.text : '';
                });
                if (!cells[0] || cells[0].startsWith('备注')) continue;
                if (any(cells, cell => cell.length > MAX_CELL)) {
                    skipped++;
                    continue;
                }
                const day = weekday(cells[1]);
                if (day) cells[1] = String(day);
                const span = rowPeriod(cells[2]);
                if (span && /\r|\n/.test(cells[2])) cells[2] = span.join('-');
                cells[3] = normalizeRoom(cells[3]);
                cells[6] = normalizeWeeks(cells[6]) || cells[6];
                rows.push(cells);
            }
            return {rows, skipped};
        }
        return null;
    }

    function normalizeWeeks(value) {
        const weeks = value.normalize('NFKC').match(WEEK_VALUE);
        return weeks ? weeks[0].replace(/\s+/g, '') : '';
    }

    function normalizeRoom(value) {
        return value.replace(/\s*([-–—－])\s*/g, '$1').replace(/\s*\n\s*(?=\d)/g, '').trim();
    }

    function labelLines(element) {
        const text = rendered(element);
        const pattern = /(上课周次|上课周数|周次|周数|上课地点|上课场地|教学场地|上课教室|教室|地点|场地|任课教师|授课教师|教师|老师|校区|教学班|班级|课程代码|课程号|考核方式)\s*[:：]/g;
        const labels = Array.from(text.matchAll(pattern));
        if (!labels.length) return '';
        const title = text.slice(0, labels[0].index).trim();
        if (!title || title.length > 130) return '';
        const lines = [title.replace(/\n\s*/g, '')];
        let weeks = normalizeWeeks(title);
        for (let i = 0; i < labels.length; i++) {
            const {0: label, 1: field, index} = labels[i];
            const value = text.slice(index + label.length, labels[i + 1]?.index).trim();
            if (!value || value.length > 130) continue;
            if (/周[次数]/.test(field)) weeks = normalizeWeeks(value) || weeks;
            else if (ROOM_LABEL.test(label)) lines.push('教室：' + normalizeRoom(value));
            else if (TEACHER_LABEL.test(label)) lines.push('教师：' + value.split('\n')[0]);
            else if (field === '校区') lines.push('校区：' + value.split('\n')[0]);
        }
        if (!weeks) return '';
        const period = title.replace(/\s+/g, '').match(PERIOD);
        if (period) {
            lines[0] = lines[0].replace(/[（(]?\s*\d{1,2}(?:[-~～至到—–－]\d{1,2})?\s*节[）)]?.*$/, '').trim();
            lines.push(period[0]);
        }
        lines.push(weeks);
        return lines.join('\n');
    }

    function iconLines(element) {
        const icons = matching(element.querySelectorAll('.glyphicon, .fa, .fas'), visible);
        if (!icons.length) return '';
        const range = element.ownerDocument.createRange();
        range.selectNodeContents(element);
        range.setEndBefore(icons[0]);
        const nameElement = Array.from(element.querySelectorAll('strong, b, .kcmc, .course-name'))
            .find(node => visible(node) && Boolean(node.compareDocumentPosition(icons[0]) & 4));
        const name = nameElement ? rendered(nameElement).replace(/\n\s*/g, '')
            : range.toString().trim().split('\n').map(line => line.trim()).find(Boolean);
        if (!name || name.length > 130) return '';
        const lines = [name];
        for (let i = 0; i < icons.length; i++) {
            const icon = icons[i];
            let label = '';
            if (icon.matches('.glyphicon-map-marker, .fa-map-marker, .fa-map-marker-alt')) label = '教室';
            else if (icon.matches('.glyphicon-user, .fa-user')) label = '教师';
            else if (icon.matches('.glyphicon-calendar, .fa-calendar, .fa-calendar-alt')) label = '周次';
            else if (!icon.matches('.glyphicon-time, .fa-clock, .fa-clock-o')) continue;
            range.selectNodeContents(element);
            range.setStartAfter(icon);
            if (icons[i + 1]) range.setEndBefore(icons[i + 1]);
            const value = range.toString().trim();
            if (!value || value.length > 120) continue;
            if (label === '教室') {
                lines.push('教室：' + normalizeRoom(value.replace(ROOM_LABEL, '')));
            } else if (label === '教师') {
                lines.push('教师：' + value.replace(TEACHER_LABEL, '').split('\n')[0]);
            } else {
                const period = value.replace(/\s+/g, '').match(PERIOD);
                if (!label && period) lines.push(period[0]);
                const weeks = normalizeWeeks(value);
                if (weeks) lines.push(weeks);
            }
        }
        return any(lines, line => WEEK.test(line)) ? lines.join('\n') : '';
    }

    function linesWithLabels(element) {
        const structured = iconLines(element) || labelLines(element);
        if (structured) return structured;
        const lines = matching(rendered(element).split('\n').map(line => line.trim()), Boolean);
        const labeledIcons = [
            ['.glyphicon-user, .fa-user', '教师'],
            ['.glyphicon-map-marker, .fa-map-marker', '教室']
        ];
        for (const [selector, label] of labeledIcons) {
            for (const icon of element.querySelectorAll(selector)) {
                const row = icon.closest('p, li');
                if (!row || !element.contains(row)) continue;
                const text = rendered(row);
                const index = lines.indexOf(text);
                if (index > 0 && !/[:：]/.test(text)) lines[index] = label + '：' + text;
            }
        }
        return lines.join('\n');
    }

    function courseBlocks(cell) {
        const cards = matching(cell.querySelectorAll(CARD), card => visible(card) &&
            !any(card.querySelectorAll(CARD), visible));
        if (cards.length) return matching(cards.map(linesWithLabels), Boolean);
        const text = rendered(cell);
        const paragraphs = matching(text.split(/\n\s*\n|\n?[-—]{3,}\n?/), Boolean);
        if (paragraphs.length > 1 && !any(paragraphs, part => !(part.includes('\n') && (WEEK.test(part) || PERIOD.test(part))))) {
            return paragraphs;
        }
        return text ? [linesWithLabels(cell)] : [];
    }

    function combinedList(matrix) {
        const labels = ['星期', '节次', '课表信息'];
        const columns = row => labels.map(label => row.findIndex(slot => slot && field(slot.text) === label));
        const header = matrix.findIndex((row, index) => index < 12 && !any(columns(row), column => column < 0));
        if (header < 0) return null;
        const [dayColumn, periodColumn, infoColumn] = columns(matrix[header]);
        const rows = [['节次', ...Array.from(DAYS, day => '星期' + day)]];
        let groupDay = 0;
        let groupRange = null;
        let skipped = 0;
        for (let r = header + 1; r < matrix.length; r++) {
            const dayCell = matrix[r][dayColumn];
            const periodCell = matrix[r][periodColumn];
            const infoCell = matrix[r][infoColumn];
            const day = dayCell && weekday(dayCell.text);
            if (day && dayCell === infoCell) {
                // The wider layout can put the day in its own full-width row.
                groupDay = day;
                groupRange = null;
                continue;
            }
            if (day) groupDay = 0;
            if (groupDay && dayCell) groupRange = rowPeriod(dayCell.text) || groupRange;
            const range = day ? periodCell && rowPeriod(periodCell.text) : groupRange;
            if (!(day || groupDay) || !infoCell || infoCell.row !== r || !infoCell.text) continue;
            const blocks = [];
            for (let block of courseBlocks(infoCell.cell)) {
                if (!WEEK.test(block) || block.length > MAX_CELL || (!range && !PERIOD.test(block))) {
                    skipped++;
                    continue;
                }
                if (!PERIOD.test(block)) block += '\n' + range.join('-') + '节';
                blocks.push(block);
            }
            if (!blocks.length) continue;
            const row = [range ? String(range[0]) : '', '', '', '', '', '', '', ''];
            row[day || groupDay] = blocks.join('\n\n');
            rows.push(row);
        }
        return {rows, skipped};
    }

    function gridRows(matrix) {
        for (let i = 0; i < Math.min(matrix.length, 12); i++) {
            const days = new Map();
            matrix[i].forEach((slot, column) => {
                if (!slot || slot.across !== 1) return;
                const day = weekday(slot.text);
                if (day > 0) days.set(day, column);
            });
            if (days.size < 5) continue;

            const left = Math.min(...days.values());
            const periods = matrix.map(row => {
                for (let c = left - 1; c >= 0; c--) {
                    const candidate = row[c] && rowPeriod(row[c].text);
                    if (candidate) return candidate;
                }
                return null;
            });
            const rows = [['节次', ...Array.from(DAYS, day => '星期' + day)]];
            let skipped = 0;
            for (let r = i + 1; r < matrix.length; r++) {
                const row = ['', '', '', '', '', '', '', ''];
                if (periods[r]) row[0] = String(periods[r][0]);
                for (const [day, column] of days) {
                    const slot = matrix[r][column];
                    if (!slot || slot.row !== r || slot.across !== 1 || !slot.text || /^(?:[\s–—-]+|无|空)$/.test(slot.text)) continue;
                    if (slot.text.length > MAX_CELL) {
                        skipped++;
                        continue;
                    }
                    const first = periods[r];
                    const last = periods[Math.min(r + slot.down - 1, matrix.length - 1)];
                    const blocks = [];
                    for (let block of courseBlocks(slot.cell)) {
                        const courseName = block.split('\n')[0].trim();
                        if (/^(?:备注|说明)[:：]/.test(courseName)) continue;
                        if (!courseName || !/[A-Za-z\d\u3400-\u9fff]/.test(courseName)) continue;
                        if (!PERIOD.test(block)) {
                            if (!first || !last || last[1] < first[0] || !WEEK.test(block)) {
                                skipped++;
                                continue;
                            }
                            block += '\n' + (first[0] === last[1] ? first[0] : first[0] + '-' + last[1]) + '节';
                        }
                        blocks.push(block);
                    }
                    row[day] = blocks.join('\n\n');
                }
                if (any(row.slice(1), Boolean)) rows.push(row);
            }
            return {rows, skipped};
        }
        return null;
    }

    function activeView(doc) {
        const selected = new Set();
        for (const button of doc.querySelectorAll('button, a, [role="tab"], [role="button"]')) {
            const label = field(rendered(button));
            if ((label === '表格' || label === '列表') && (
                    button.matches('.active, .btn-primary, [aria-selected="true"], [aria-pressed="true"]') ||
                    button.parentElement?.matches('li.active'))) selected.add(label);
        }
        return selected.size === 1 ? [...selected][0] : '';
    }

    const results = [];
    const topOrigin = document.location.origin;
    const directOrigin = 'http://59.74.174.150';
    const webVpnOrigin = 'https://webvpn.xust.edu.cn';
    const zhengfangPath = '/jwglxt/kbcx/';
    const directSession = topOrigin === directOrigin
        && document.location.pathname.startsWith(zhengfangPath);
    function scan(doc, depth) {
        if (!doc || depth > 2 || !doc.defaultView || doc.location.origin !== topOrigin) return;
        const host = doc.location.hostname;
        const pathname = doc.location.pathname;
        const direct = directSession && pathname.startsWith(zhengfangPath);
        const webVpn = doc.location.origin === webVpnOrigin;
        const zhengfang = pathname.startsWith(zhengfangPath);
        if (webVpn && ((!zhengfang && !pathname.startsWith('/webvpn/')) || pathname.includes('/authserver/'))) return;
        const schoolHttps = doc.location.protocol === 'https:' && host !== 'ids.xust.edu.cn'
            && (host === 'xust.edu.cn' || host.endsWith('.xust.edu.cn'));
        if (!direct && !schoolHttps) return;
        if (any(doc.querySelectorAll('input[type="password"]'), visible)) return;
        const titles = headings(doc);
        const timetablePath = zhengfang || (webVpn && pathname.includes(zhengfangPath));
        const personalPage = any(titles, title => /个人课表|我的课表|学生课表/.test(title));
        if (timetablePath || personalPage) {
            const tables = [...new Set([
                ...doc.querySelectorAll('[id^="kbgrid_table"], #kblist_table'),
                ...doc.querySelectorAll('table, [role="grid"]')
            ])];
            const selected = activeView(doc);
            for (const table of tables.slice(0, 45)) {
                if (!visible(table)) continue;
                const matrix = tableMatrix(table);
                const list = listRows(matrix) || combinedList(matrix);
                const result = list || gridRows(matrix);
                if (result && result.rows.length > 1) {
                    const firstRows = matrix.slice(0, 2).flatMap(row => matching(row, Boolean).map(slot => slot.text));
                    const known = table.matches('[id^="kbgrid_table"], [id^="kblist_table"]');
                    const rank = (selected && selected === (list ? '列表' : '表格') ? 2 : 0) + (known ? 1 : 0);
                    results.push({term: termFrom(doc, [...firstRows, ...titles]), rank, ...result});
                }
            }
        }
        for (const frame of Array.from(doc.querySelectorAll('iframe, frame')).slice(0, 12)) {
            if (visible(frame) && frame.contentDocument) scan(frame.contentDocument, depth + 1);
        }
    }

    scan(document, 0);
    if (onlyCheck) return results.length > 0;
    results.sort((left, right) => right.rank - left.rank);
    const ranged = [];
    let length = 2;
    for (const candidate of results) {
        length += JSON.stringify(candidate).length + 1;
        if (length > MAX_RESULT) break;
        ranged.push(candidate);
    }
    return ranged;
})
