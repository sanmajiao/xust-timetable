package cn.sanmajiao.xustschedule;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class PortalCapture {
    private static final int MAX_CAPTURE_CHARS = 220_000;
    private static final int MAX_PAYLOAD_CHARS = 75_000;

    private PortalCapture() {}

    static JSONObject select(String value) throws JSONException {
        if (value == null || "null".equals(value)) return null;
        if (value.length() > MAX_CAPTURE_CHARS) throw new JSONException("课表网页数据过多。");
        JSONArray candidates;
        try {
            candidates = new JSONArray(value);
        } catch (JSONException malformedPage) {
            throw new JSONException("网页返回的课表数据不完整。可重新查询，或下载后导入。");
        }
        int bestRank = Integer.MIN_VALUE;
        Importer.Result accepted = null;
        boolean conflict = false;
        for (int i = 0; i < candidates.length(); i++) {
            JSONObject candidate = candidates.optJSONObject(i);
            if (candidate == null) continue;
            int rank = candidate.optInt("rank");
            if (rank < bestRank) continue;
            Importer.Result parsed;
            try {
                parsed = Importer.json(candidate);
            } catch (JSONException invalidCandidate) {
                continue;
            }
            if (parsed.entries.isEmpty()) continue;
            if (rank > bestRank) {
                bestRank = rank;
                accepted = parsed;
                conflict = false;
            } else if (accepted != null) {
                boolean sameTerm = parsed.id.isEmpty() || accepted.id.isEmpty() || parsed.id.equals(accepted.id);
                boolean includesAccepted = parsed.entries.keySet().containsAll(accepted.entries.keySet());
                boolean includesParsed = accepted.entries.keySet().containsAll(parsed.entries.keySet());
                if (!sameTerm || (!includesAccepted && !includesParsed)) {
                    conflict = true;
                } else if (includesAccepted && (!includesParsed || parsed.skipped < accepted.skipped)) {
                    if (parsed.id.isEmpty()) parsed.id = accepted.id;
                    accepted = parsed;
                } else if (accepted.id.isEmpty()) {
                    accepted.id = parsed.id;
                }
            }
        }
        if (conflict) throw new JSONException("当前页面有多张不同的课表，可切换到校方「列表」或下载后导入。");
        return accepted == null ? null : encode(accepted);
    }

    static JSONObject encode(Importer.Result result) throws JSONException {
        if (result.entries.size() > 500) throw new JSONException("请选择单个学期的个人课表（最多 500 条）。");
        JSONArray courses = new JSONArray();
        for (Schedule.Course course : result.entries.values()) courses.put(course.json());
        JSONObject payload = new JSONObject().put("courses", courses)
            .put("term", result.id).put("skipped", result.skipped);
        if (result.start != null) payload.put("start", result.start.toString());
        if (result.times != null) payload.put("times", new JSONArray(result.times));
        if (payload.toString().length() > MAX_PAYLOAD_CHARS) throw new JSONException("课表内容过多。");
        return payload;
    }

    static Importer.Result decode(JSONObject payload) throws JSONException {
        Importer.Result result = new Importer.Result();
        result.id = Schedule.termId(payload.optString("term"));
        result.skipped = payload.optInt("skipped");
        if (payload.has("start")) result.start = java.time.LocalDate.parse(payload.getString("start"));
        JSONArray times = payload.optJSONArray("times");
        if (times != null) {
            result.times = new String[Schedule.MAX_PERIODS];
            for (int i = 0; i < Math.min(times.length(), result.times.length); i++) {
                if (!times.isNull(i)) result.times[i] = times.optString(i);
            }
        }
        JSONArray courses = payload.getJSONArray("courses");
        for (int i = 0; i < courses.length(); i++) result.add(Schedule.Course.load(courses.getJSONObject(i)));
        return result;
    }
}

