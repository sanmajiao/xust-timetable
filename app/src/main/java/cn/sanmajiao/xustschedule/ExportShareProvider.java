package cn.sanmajiao.xustschedule;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;

/**
 * 原生只读导出分享 {@link ContentProvider}，无需引入 AndroidX FileProvider。
 *
 * <p>调用方：{@link ExportFlow}（写入临时文件并生成 {@code content://} URI 交给系统分享面板）
 * 以及接收分享文件的第三方应用（微信、QQ、系统文件管理器等）。
 *
 * <p>安全边界：
 * 1. 只开放 {@code cacheDir/exports/} 下的单层文件名，严格拒绝包含路径分隔符或 {@code ..} 的访问；
 * 2. 仅支持只读模式打开（{@code ParcelFileDescriptor.MODE_READ_ONLY}），禁止外部写入或删除；
 * 3. 写入新文件前自动清理 24 小时前或超出保留上限（最多 8 份）的旧临时文件，防止缓存堆积。
 *
 * <p>停用方式：移除清单中的 {@code <provider>} 与 {@link ExportFlow} 的分享入口即可。
 */
public final class ExportShareProvider extends ContentProvider {
    private static final String DIR = "exports";
    private static final int MAX_FILES = 8;
    private static final long MAX_AGE_MS = 86_400_000L;

    static Uri stage(Context context, String fileName, byte[] data) throws IOException {
        String safe = safeName(fileName);
        if (safe == null) throw new IOException("非法文件名");
        File dir = new File(context.getCacheDir(), DIR);
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("无法创建导出缓存目录");
        cleanup(dir);
        File target = new File(dir, safe);
        try (FileOutputStream out = new FileOutputStream(target)) {
            out.write(data);
        }
        return new Uri.Builder()
                .scheme("content")
                .authority(context.getPackageName() + ".exports")
                .appendPath(safe)
                .build();
    }

    private static void cleanup(File dir) {
        File[] files = dir.listFiles();
        if (files == null || files.length == 0) return;
        long cutoff = System.currentTimeMillis() - MAX_AGE_MS;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
        for (int i = 0; i < files.length; i++) {
            File f = files[i];
            if (f.isFile() && (i >= MAX_FILES - 1 || f.lastModified() < cutoff)) {
                // 清理失败不阻断本次分享
                f.delete();
            }
        }
    }

    private static String safeName(String segment) {
        if (segment == null || segment.isEmpty()) return null;
        if (segment.contains("/") || segment.contains("\\") || segment.contains("..")) return null;
        return segment;
    }

    private File resolve(Uri uri) throws FileNotFoundException {
        Context context = getContext();
        if (context == null || uri == null) throw new FileNotFoundException("Missing context");
        java.util.List<String> segments = uri.getPathSegments();
        if (segments == null || segments.size() != 1) throw new FileNotFoundException("Invalid path");
        String name = safeName(segments.get(0));
        if (name == null) throw new FileNotFoundException("Unsafe name");
        File file = new File(new File(context.getCacheDir(), DIR), name);
        if (!file.isFile()) throw new FileNotFoundException("Export file missing");
        return file;
    }

    @Override public boolean onCreate() { return true; }

    @Override public String getType(Uri uri) {
        String path = uri == null ? "" : uri.getLastPathSegment();
        if (path == null) return "application/octet-stream";
        String lower = path.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".pdf")) return "application/pdf";
        if (lower.endsWith(".json")) return "application/json";
        if (lower.endsWith(".csv")) return "text/csv";
        if (lower.endsWith(".ics")) return "text/calendar";
        return "application/octet-stream";
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        File file;
        try {
            file = resolve(uri);
        } catch (FileNotFoundException missing) {
            return null;
        }
        String[] cols = projection != null ? projection : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor cursor = new MatrixCursor(cols, 1);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = file.getName();
            else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = file.length();
        }
        cursor.addRow(row);
        return cursor;
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (mode == null || !mode.equals("r")) throw new SecurityException("仅允许只读访问导出文件");
        return ParcelFileDescriptor.open(resolve(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String selection, String[] selectionArgs) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) { throw new UnsupportedOperationException(); }
}
