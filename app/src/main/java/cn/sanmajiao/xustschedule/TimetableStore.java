package cn.sanmajiao.xustschedule;

import android.util.AtomicFile;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.TreeMap;

final class TimetableStore {
    private final AtomicFile file;

    static final class State {
        final TreeMap<String, Schedule.Term> terms = new TreeMap<>();
        String selected = "";
    }

    TimetableStore(File filesDirectory) {
        file = new AtomicFile(new File(filesDirectory, "timetable-v1.json"));
    }

    State read() throws IOException, JSONException {
        State state = new State();
        JSONObject root;
        try {
            root = new JSONObject(new String(file.readFully(), StandardCharsets.UTF_8));
        } catch (FileNotFoundException missing) {
            if (file.getBaseFile().exists()) throw missing;
            return state;
        }
        if (root.getInt("version") != 1) throw new JSONException("Unsupported timetable version");
        JSONArray stored = root.getJSONArray("terms");
        for (int i = 0; i < stored.length(); i++) {
            Schedule.Term term = Schedule.Term.load(stored.getJSONObject(i));
            state.terms.put(term.id, term);
        }
        String selected = root.optString("selected");
        state.selected = state.terms.containsKey(selected)
                ? selected : state.terms.isEmpty() ? "" : state.terms.lastKey();
        return state;
    }

    void write(State state) throws IOException, JSONException {
        JSONArray terms = new JSONArray();
        for (Schedule.Term term : state.terms.values()) terms.put(term.json());
        byte[] data = new JSONObject().put("version", 1).put("selected", state.selected)
                .put("terms", terms).toString().getBytes(StandardCharsets.UTF_8);
        FileOutputStream stream = null;
        try {
            stream = file.startWrite();
            stream.write(data);
            stream.getFD().sync();
        } catch (IOException | RuntimeException failure) {
            file.failWrite(stream);
            throw failure;
        }
        file.finishWrite(stream);
        if (!java.util.Arrays.equals(data, file.readFully())) {
            throw new IOException("Could not commit timetable");
        }
    }
}

