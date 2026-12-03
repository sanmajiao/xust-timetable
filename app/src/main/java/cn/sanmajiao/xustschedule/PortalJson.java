package cn.sanmajiao.xustschedule;

import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

/** Decodes the timetable returned by the signed-in school page. */
final class PortalJson {
    private PortalJson() {}

    static Importer.Result decode(String evaluated) throws JSONException {
        if (evaluated == null || "null".equals(evaluated)) throw new JSONException("没有读到接口数据");
        Object text = new JSONTokener(evaluated).nextValue();
        if (!(text instanceof String) || ((String) text).isEmpty()) throw new JSONException("没有读到接口数据");
        Importer.Result result = Importer.json(new JSONObject((String) text));
        if (result.entries.isEmpty()) throw new JSONException("接口数据中没有课程");
        return result;
    }
}
