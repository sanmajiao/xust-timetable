package cn.sanmajiao.xustschedule;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class AppRelease {
    private static final Pattern VERSION = Pattern.compile("v?(\\d{1,5})\\.(\\d{1,5})\\.(\\d{1,5})");
    private static final String HOME = "https://github.com/sanmajiao/xust-timetable";

    final String version;
    final String download;

    private AppRelease(String version, String download) {
        this.version = version;
        this.download = download;
    }

    static AppRelease find(String releases, String installed) throws JSONException {
        long best = order(installed);
        AppRelease available = null;
        JSONArray entries = new JSONArray(releases);
        for (int index = 0; index < entries.length(); index++) {
            JSONObject release = entries.optJSONObject(index);
            if (release == null || release.optBoolean("draft") || release.optBoolean("prerelease")) continue;
            String tag = release.optString("tag_name");
            long candidate = order(tag);
            if (candidate <= best) continue;
            JSONArray assets = release.optJSONArray("assets");
            if (assets == null) continue;
            String version = tag.startsWith("v") ? tag.substring(1) : tag;
            String file = "xust-timetable-" + version + ".apk";
            String download = HOME + "/releases/download/" + tag + "/" + file;
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.optJSONObject(i);
                if (asset == null || !file.equals(asset.optString("name"))
                        || !"uploaded".equals(asset.optString("state"))
                        || !download.equals(asset.optString("browser_download_url"))) continue;
                best = candidate;
                available = new AppRelease(version, download);
                break;
            }
        }
        return available;
    }

    private static long order(String version) {
        Matcher match = VERSION.matcher(version);
        if (!match.matches()) return -1;
        return (Long.parseLong(match.group(1)) * 100_000 + Long.parseLong(match.group(2))) * 100_000
                + Long.parseLong(match.group(3));
    }
}

