package cn.sanmajiao.xustschedule;

import android.content.Context;
import java.io.InputStream;

final class CourseFile {
    private CourseFile() {}

    static Importer.Result read(Context context, InputStream input) throws Exception {
        byte[] data = Importer.read(input, Importer.LIMIT);
        for (int i = 0; i < Math.min(8, data.length - 4); i++) {
            if (data[i] == '%' && data[i + 1] == 'P' && data[i + 2] == 'D'
                    && data[i + 3] == 'F' && data[i + 4] == '-') {
                return PdfPlugin.read(context, data);
            }
        }
        return Importer.file(data);
    }
}

