package com.example.bizyairmobile;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.webkit.MimeTypeMap;
import java.io.File;
import java.io.FileNotFoundException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.Locale;

public class ResultFileProvider extends ContentProvider {
    public static Uri uriFor(Context context, File file) {
        try {
            String encoded = URLEncoder.encode(file.getCanonicalPath(), "UTF-8");
            return Uri.parse("content://" + context.getPackageName() + ".files/file/" + encoded);
        } catch (Exception e) {
            return Uri.fromFile(file);
        }
    }

    @Override public boolean onCreate() { return true; }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        try {
            String encoded = uri.getLastPathSegment();
            String path = URLDecoder.decode(encoded, "UTF-8");
            File file = new File(path).getCanonicalFile();
            Context c = getContext();
            if (c == null) throw new SecurityException("No context");
            File ext = c.getExternalFilesDir(null);
            File files = c.getFilesDir();
            String canon = file.getCanonicalPath();
            boolean allowed = false;
            if (ext != null && canon.startsWith(ext.getCanonicalPath())) allowed = true;
            if (files != null && canon.startsWith(files.getCanonicalPath())) allowed = true;
            if (!allowed) throw new SecurityException("File is outside app storage");
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
        } catch (Exception e) {
            throw new FileNotFoundException(String.valueOf(e.getMessage()));
        }
    }

    @Override public String getType(Uri uri) {
        String name = uri.getLastPathSegment();
        String ext = MimeTypeMap.getFileExtensionFromUrl(name == null ? "" : name).toLowerCase(Locale.US);
        String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        if (mime != null) return mime;
        if (name != null && (name.endsWith(".glb") || name.endsWith(".gltf"))) return "model/gltf-binary";
        return "application/octet-stream";
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String selection, String[] selectionArgs) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) { return 0; }
}
