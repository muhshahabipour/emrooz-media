package com.personal.rozplaytv;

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

/** Grants the system installer read access to one staged APK. */
public final class UpdateApkProvider extends ContentProvider {
    static File directory(Context context){return new File(context.getCacheDir(),"rooz-updates");}

    @Override public boolean onCreate(){return true;}

    private File file(Uri uri){
        String name=uri.getLastPathSegment();
        if(uri.getPathSegments().size()!=1||name==null||!name.matches("Download-Rooz-[0-9.]+\\.apk"))return null;
        File file=new File(directory(getContext()),name);
        return file.isFile()?file:null;
    }

    @Override public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{
        File file=file(uri);
        if(file==null||!"r".equals(mode))throw new FileNotFoundException();
        return ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public String getType(Uri uri){return "application/vnd.android.package-archive";}

    @Override public Cursor query(Uri uri,String[] projection,String selection,String[] args,String sort){
        File file=file(uri);
        String[] columns=projection==null?new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE}:projection;
        MatrixCursor result=new MatrixCursor(columns);
        if(file==null)return result;
        MatrixCursor.RowBuilder row=result.newRow();
        for(String column:columns){
            if(OpenableColumns.DISPLAY_NAME.equals(column))row.add(file.getName());
            else if(OpenableColumns.SIZE.equals(column))row.add(file.length());
            else row.add(null);
        }
        return result;
    }

    @Override public Uri insert(Uri uri,ContentValues values){throw new UnsupportedOperationException();}
    @Override public int delete(Uri uri,String selection,String[] args){throw new UnsupportedOperationException();}
    @Override public int update(Uri uri,ContentValues values,String selection,String[] args){throw new UnsupportedOperationException();}
}
