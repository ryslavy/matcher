package io.github.sumyabazar1.weather;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;

/**
 * Read-only exported provider exposing the user's selected Weather add-on city and coordinates
 * so Matcher Launcher can automatically mirror the same location on its screensaver and solar clock.
 */
public final class WeatherLocationProvider extends ContentProvider {

    static final String AUTHORITY = "io.github.sumyabazar1.weather.location";
    static final Uri CONTENT_URI = Uri.parse("content://" + AUTHORITY + "/place");
    private static final String[] COLUMNS = {"name", "lat", "lon"};

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        MatrixCursor cursor = new MatrixCursor(COLUMNS, 1);
        Context ctx = getContext();
        if (ctx == null) return cursor;
        SharedPreferences place = ctx.getSharedPreferences("place", Context.MODE_PRIVATE);
        String name = place.getString("name", "");
        if (name == null) name = "";
        name = name.trim();
        if (name.isEmpty() || !place.contains("lat") || !place.contains("lon")) {
            return cursor;
        }
        double lat = Double.longBitsToDouble(place.getLong("lat", 0L));
        double lon = Double.longBitsToDouble(place.getLong("lon", 0L));
        if (Double.isNaN(lat) || Double.isInfinite(lat) || lat < -90.0 || lat > 90.0) return cursor;
        if (Double.isNaN(lon) || Double.isInfinite(lon) || lon < -180.0 || lon > 180.0) return cursor;
        cursor.addRow(new Object[]{name, lat, lon});
        return cursor;
    }

    @Override
    public String getType(Uri uri) {
        return "vnd.android.cursor.item/vnd." + AUTHORITY + ".place";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("Read-only provider");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("Read-only provider");
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("Read-only provider");
    }
}
