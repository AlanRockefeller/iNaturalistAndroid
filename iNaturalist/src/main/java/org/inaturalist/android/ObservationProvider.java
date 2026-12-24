package org.inaturalist.android;

import java.util.ArrayList;

import org.apache.commons.lang3.StringUtils;
import org.tinylog.Logger;

import android.content.ContentProvider;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.UriMatcher;
import android.database.Cursor;
import android.database.SQLException;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.database.sqlite.SQLiteQueryBuilder;
import android.net.Uri;
import android.os.Bundle;
import android.provider.BaseColumns;
import android.provider.MediaStore;
import androidx.core.content.ContextCompat;
import android.text.TextUtils;

public class ObservationProvider extends ContentProvider {
    private static final String TAG = "ObservationProvider";
    private static final String DATABASE_NAME = "inaturalist.db";
    private static final int DATABASE_VERSION = 23;
    private static final SQLiteCursorFactory sFactory;
    public static final UriMatcher URI_MATCHER;
    public static final String DO_NOT_CHANGE_UPDATE_TIME = "do_not_change_update_time";
    /** Saved together with an observation, see ObservationEdits */
    static final String BEFORE_EDIT = "before_edit", GET_BEFORE_EDIT = "get_before_edit";
    /** Numbers of new rows start here, far above the IDs on the server */
    private static final int FIRST_LOCAL_ID = 2000000001;
    /** Earlier versions counted from 1, so no phone got this far. Nearly all IDs on the server are higher. */
    private static final int MAX_OLD_LOCAL_ID = 1000000;

    static {
        sFactory = new SQLiteCursorFactory(true);
        URI_MATCHER = new UriMatcher(UriMatcher.NO_MATCH);
        URI_MATCHER.addURI(Observation.AUTHORITY, "observations", Observation.OBSERVATIONS_URI_CODE);
        URI_MATCHER.addURI(Observation.AUTHORITY, "observations/#", Observation.OBSERVATION_ID_URI_CODE);
        URI_MATCHER.addURI(ObservationPhoto.AUTHORITY, "observation_photos", ObservationPhoto.OBSERVATION_PHOTOS_URI_CODE);
        URI_MATCHER.addURI(ObservationPhoto.AUTHORITY, "observation_photos/#", ObservationPhoto.OBSERVATION_PHOTO_ID_URI_CODE);
        URI_MATCHER.addURI(ObservationSound.AUTHORITY, "observation_sounds", ObservationSound.OBSERVATION_SOUNDS_URI_CODE);
        URI_MATCHER.addURI(ObservationSound.AUTHORITY, "observation_sounds/#", ObservationSound.OBSERVATION_SOUND_ID_URI_CODE);
        URI_MATCHER.addURI(Project.AUTHORITY, "projects", Project.PROJECTS_URI_CODE);
        URI_MATCHER.addURI(Project.AUTHORITY, "projects/#", Project.PROJECT_ID_URI_CODE);
        URI_MATCHER.addURI(ProjectObservation.AUTHORITY, "project_observations", ProjectObservation.PROJECT_OBSERVATIONS_URI_CODE);
        URI_MATCHER.addURI(ProjectObservation.AUTHORITY, "project_observations/#", ProjectObservation.PROJECT_OBSERVATION_ID_URI_CODE);
        URI_MATCHER.addURI(ProjectField.AUTHORITY, "project_fields", ProjectField.PROJECT_FIELDS_URI_CODE);
        URI_MATCHER.addURI(ProjectField.AUTHORITY, "project_fields/#", ProjectField.PROJECT_FIELD_ID_URI_CODE);
        URI_MATCHER.addURI(ProjectFieldValue.AUTHORITY, "project_field_values", ProjectFieldValue.PROJECT_FIELD_VALUES_URI_CODE);
        URI_MATCHER.addURI(ProjectFieldValue.AUTHORITY, "project_field_values/#", ProjectFieldValue.PROJECT_FIELD_VALUE_ID_URI_CODE);
    }

    /**
     * This class helps open, create, and upgrade the database file.
     */
    private static class DatabaseHelper extends SQLiteOpenHelper {

        Context mContext;

        DatabaseHelper(Context context) {
            super(context, DATABASE_NAME, sFactory, DATABASE_VERSION);
            mContext = context;
        }

        @Override
        public void onCreate(SQLiteDatabase db) {
            db.execSQL(Observation.sqlCreate());
            db.execSQL(ObservationPhoto.sqlCreate());
            db.execSQL(ObservationSound.sqlCreate());
            db.execSQL(Project.sqlCreate());
            db.execSQL(ProjectObservation.sqlCreate());
            db.execSQL(ProjectField.sqlCreate());
            db.execSQL(ProjectFieldValue.sqlCreate());
        }

        /** Once after the app was started, so nothing is using these rows yet */
        @Override
        public void onOpen(SQLiteDatabase db) {
            super.onOpen(db);
            if (db.isReadOnly()) return;
            db.beginTransaction();
            try {
                if (ObservationEdits.createTable(db)) setAsideLeftovers(db);
                deleteLeftovers(db);
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
        }

        /**
         * Once after updating. Earlier versions left fields and projects of discarded new observations behind, under a local
         * number that can also be the server ID of another observation. A field that was downloaded has an ID, so it isn't one
         * of those. Otherwise it can't be told, so it must not be sent. From now on this can't happen any more.
         */
        private void setAsideLeftovers(SQLiteDatabase db) {
            String setAside = "UPDATE %s SET observation_id = -observation_id WHERE %s"
                    + " AND observation_id > 0 AND observation_id < " + MAX_OLD_LOCAL_ID
                    + " AND NOT EXISTS (SELECT 1 FROM " + Observation.TABLE_NAME + " o WHERE o.id IS NULL AND o._id = observation_id)"
                    + " AND EXISTS (SELECT 1 FROM " + Observation.TABLE_NAME + " o WHERE o.id = observation_id)";
            db.execSQL(String.format(setAside, ProjectFieldValue.TABLE_NAME, "id IS NULL AND (_synced_at IS NULL OR _updated_at > _synced_at)"));
            db.execSQL(String.format(setAside, ProjectObservation.TABLE_NAME, "is_new = 1"));
        }

        private void deleteLeftovers(SQLiteDatabase db) {
            // Fields and projects of a new observation that was deleted before its rows were deleted with it. They
            // must not end up with an observation that has the same number as its ID on the server.
            String noOwner = " AND NOT EXISTS (SELECT 1 FROM " + Observation.TABLE_NAME + " o WHERE o.id = %1$s.observation_id"
                    + " OR (o.id IS NULL AND o._id = %1$s.observation_id))";
            db.delete(ProjectFieldValue.TABLE_NAME, "observation_id > 0 AND (_synced_at IS NULL OR _updated_at > _synced_at)" + String.format(noOwner, ProjectFieldValue.TABLE_NAME), null);
            db.delete(ProjectObservation.TABLE_NAME, "observation_id > 0 AND is_new = 1" + String.format(noOwner, ProjectObservation.TABLE_NAME), null);
        }

        @Override
        public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
            Logger.tag(TAG).warn("Upgrading database from version " + oldVersion + " to " + newVersion);

            // Do any changes to the existing tables (e.g. add columns), according to the new DB version

            if (oldVersion < 7) {
                addColumnIfNotExists(db, ObservationPhoto.TABLE_NAME, "uuid", "TEXT");
                addColumnIfNotExists(db, Observation.TABLE_NAME, "uuid", "TEXT");
            }
            if (oldVersion < 8) {
                addColumnIfNotExists(db, Observation.TABLE_NAME, "preferred_common_name", "TEXT");
            }
            if (oldVersion < 9) {
                addColumnIfNotExists(db, ObservationPhoto.TABLE_NAME, "photo_filename", "TEXT");
            }
            if (oldVersion < 10) {
                // Need to change the constraint of the project field table - which is only possible
                // by recreating the table
                db.execSQL("DROP TABLE IF EXISTS " + ProjectField.TABLE_NAME);
                db.execSQL(ProjectField.sqlCreate());
                // Re-populate the table
                Intent serviceIntent = new Intent(INaturalistService.ACTION_GET_JOINED_PROJECTS_ONLINE, null, mContext, INaturalistService.class);
                INaturalistService.callService(mContext, serviceIntent);
            }
            if (oldVersion < 11) {
                // Add a "is_deleted" column to ObservationPhoto
                addColumnIfNotExists(db, ObservationPhoto.TABLE_NAME, "is_deleted", "INTEGER");
            }
            if (oldVersion < 12) {
                // Add a "original_photo_filename" column to ObservationPhoto
                addColumnIfNotExists(db, ObservationPhoto.TABLE_NAME, "original_photo_filename", "TEXT");
            }
            if (oldVersion < 13) {
                // Add a "private_place_guess" column to Observation
                addColumnIfNotExists(db, Observation.TABLE_NAME, "private_place_guess", "TEXT");
            }
            if (oldVersion < 14) {
                // Add a "owners_identification_from_vision" column to Observation
                addColumnIfNotExists(db, Observation.TABLE_NAME, "owners_identification_from_vision", "INTEGER");
            }
            if (oldVersion < 15) {
                // Add a "project_type" column to Project
                addColumnIfNotExists(db, Project.TABLE_NAME, "project_type", "TEXT");
            }
            if (oldVersion < 16) {
                // Add "scientific_name", "rank" and "rank_level" columns to Observation
                addColumnIfNotExists(db, Observation.TABLE_NAME, "scientific_name", "TEXT");
                addColumnIfNotExists(db, Observation.TABLE_NAME, "rank", "TEXT");
                addColumnIfNotExists(db, Observation.TABLE_NAME, "rank_level", "INTEGER");
            }
            if (oldVersion < 17) {
                // New "observation_sounds" table
                db.execSQL(ObservationSound.sqlCreate());
            }
            if (oldVersion < 18) {
                // New prefers_community_taxon column for observation
                addColumnIfNotExists(db, Observation.TABLE_NAME, "prefers_community_taxon", "TEXT DEFAULT NULL");
            }
            if (oldVersion < 19) {
                // New observation_uuid columns for observation photo and observation sound
                addColumnIfNotExists(db, ObservationPhoto.TABLE_NAME, "observation_uuid", "TEXT DEFAULT NULL");
                addColumnIfNotExists(db, ObservationSound.TABLE_NAME, "observation_uuid", "TEXT DEFAULT NULL");
            }
            if (oldVersion < 20) {
                // New taxon_geoprivacy column for observation
                addColumnIfNotExists(db, Observation.TABLE_NAME, "taxon_geoprivacy", "TEXT DEFAULT NULL");
            }
            if (oldVersion < 21) {
                // New time_zone column for observation
                addColumnIfNotExists(db, Observation.TABLE_NAME, "time_zone", "TEXT DEFAULT NULL");
            }
            if (oldVersion < 22) {
                // New license column for observation
                addColumnIfNotExists(db, Observation.TABLE_NAME, "license", "TEXT DEFAULT NULL");
                // New license column for observation photo
                addColumnIfNotExists(db, ObservationPhoto.TABLE_NAME, "license", "TEXT DEFAULT NULL");
            }
            if (oldVersion < 23) {
                // New ID column for project observation
                addColumnIfNotExists(db, ProjectObservation.TABLE_NAME, "id", "INTEGER DEFAULT NULL");
            }
        }

        // Adds a new column to a table if doesn't exist already
        // @param db
        // @param tableName
        // @param columnName
        // @param columnDefinition - type + default value + contraints (e.g. "CHAR(25) DEFAULT 4 NOT NULL")
        private void addColumnIfNotExists(SQLiteDatabase db,  String tableName, String columnName, String columnDefinition) {
            Cursor cursor = db.rawQuery("SELECT * FROM " + tableName + " LIMIT 1", null);

            // See if column exists
            int columnIndex = cursor.getColumnIndex(columnName);
            cursor.close();
            if (columnIndex < 0) {
                // Add in the new column
                db.execSQL("ALTER TABLE " + tableName + " ADD COLUMN " + columnName + " " + columnDefinition + ";");
            }

        }
    }

    private DatabaseHelper mOpenHelper;

    @Override
    public boolean onCreate() {
        mOpenHelper = new DatabaseHelper(getContext());
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs,
            String sortOrder) {
        SQLiteQueryBuilder qb = new SQLiteQueryBuilder();
        String orderBy;

        switch (URI_MATCHER.match(uri)) {
        case Observation.OBSERVATIONS_URI_CODE:
            qb.setTables(Observation.TABLE_NAME);
            qb.setProjectionMap(Observation.PROJECTION_MAP);
            orderBy = TextUtils.isEmpty(sortOrder) ? Observation.DEFAULT_SORT_ORDER : sortOrder;
            break;
        case Observation.OBSERVATION_ID_URI_CODE:
            qb.setTables(Observation.TABLE_NAME);
            qb.setProjectionMap(Observation.PROJECTION_MAP);
            qb.appendWhere(Observation._ID + "=" + uri.getPathSegments().get(1));
            orderBy = TextUtils.isEmpty(sortOrder) ? Observation.DEFAULT_SORT_ORDER : sortOrder;
            break;
        case ObservationPhoto.OBSERVATION_PHOTOS_URI_CODE:
            qb.setTables(ObservationPhoto.TABLE_NAME);
            qb.setProjectionMap(ObservationPhoto.PROJECTION_MAP);
            orderBy = TextUtils.isEmpty(sortOrder) ? ObservationPhoto.DEFAULT_SORT_ORDER : sortOrder;
            break;
        case ObservationPhoto.OBSERVATION_PHOTO_ID_URI_CODE:
            qb.setTables(ObservationPhoto.TABLE_NAME);
            qb.setProjectionMap(ObservationPhoto.PROJECTION_MAP);
            qb.appendWhere(ObservationPhoto._ID + "=" + uri.getPathSegments().get(1));
            orderBy = TextUtils.isEmpty(sortOrder) ? ObservationPhoto.DEFAULT_SORT_ORDER : sortOrder;
            break;
        case ObservationSound.OBSERVATION_SOUNDS_URI_CODE:
            qb.setTables(ObservationSound.TABLE_NAME);
            qb.setProjectionMap(ObservationSound.PROJECTION_MAP);
            orderBy = TextUtils.isEmpty(sortOrder) ? ObservationSound.DEFAULT_SORT_ORDER : sortOrder;
            break;
        case ObservationSound.OBSERVATION_SOUND_ID_URI_CODE:
            qb.setTables(ObservationSound.TABLE_NAME);
            qb.setProjectionMap(ObservationSound.PROJECTION_MAP);
            qb.appendWhere(ObservationSound._ID + "=" + uri.getPathSegments().get(1));
            orderBy = TextUtils.isEmpty(sortOrder) ? ObservationSound.DEFAULT_SORT_ORDER : sortOrder;
            break;
        case Project.PROJECTS_URI_CODE:
            qb.setTables(Project.TABLE_NAME);
            qb.setProjectionMap(Project.PROJECTION_MAP);
            orderBy = TextUtils.isEmpty(sortOrder) ? Project.DEFAULT_SORT_ORDER : sortOrder;
            break;
        case Project.PROJECT_ID_URI_CODE:
            qb.setTables(Project.TABLE_NAME);
            qb.setProjectionMap(Project.PROJECTION_MAP);
            qb.appendWhere(Project._ID + "=" + uri.getPathSegments().get(1));
            orderBy = TextUtils.isEmpty(sortOrder) ? Project.DEFAULT_SORT_ORDER : sortOrder;
            break;
        case ProjectObservation.PROJECT_OBSERVATIONS_URI_CODE:
            qb.setTables(ProjectObservation.TABLE_NAME);
            qb.setProjectionMap(ProjectObservation.PROJECTION_MAP);
            orderBy = TextUtils.isEmpty(sortOrder) ? ProjectObservation.DEFAULT_SORT_ORDER : sortOrder;
            break;
        case ProjectObservation.PROJECT_OBSERVATION_ID_URI_CODE:
            qb.setTables(ProjectObservation.TABLE_NAME);
            qb.setProjectionMap(ProjectObservation.PROJECTION_MAP);
            qb.appendWhere(ProjectObservation._ID + "=" + uri.getPathSegments().get(1));
            orderBy = TextUtils.isEmpty(sortOrder) ? ProjectObservation.DEFAULT_SORT_ORDER : sortOrder;
            break;
        case ProjectField.PROJECT_FIELDS_URI_CODE:
            qb.setTables(ProjectField.TABLE_NAME);
            qb.setProjectionMap(ProjectField.PROJECTION_MAP);
            orderBy = TextUtils.isEmpty(sortOrder) ? ProjectField.DEFAULT_SORT_ORDER : sortOrder;
            break;
        case ProjectField.PROJECT_FIELD_ID_URI_CODE:
            qb.setTables(ProjectField.TABLE_NAME);
            qb.setProjectionMap(ProjectField.PROJECTION_MAP);
            qb.appendWhere(ProjectField._ID + "=" + uri.getPathSegments().get(1));
            orderBy = TextUtils.isEmpty(sortOrder) ? ProjectField.DEFAULT_SORT_ORDER : sortOrder;
            break;
        case ProjectFieldValue.PROJECT_FIELD_VALUES_URI_CODE:
            qb.setTables(ProjectFieldValue.TABLE_NAME);
            qb.setProjectionMap(ProjectFieldValue.PROJECTION_MAP);
            orderBy = TextUtils.isEmpty(sortOrder) ? ProjectFieldValue.DEFAULT_SORT_ORDER : sortOrder;
            break;
        case ProjectFieldValue.PROJECT_FIELD_VALUE_ID_URI_CODE:
            qb.setTables(ProjectFieldValue.TABLE_NAME);
            qb.setProjectionMap(ProjectFieldValue.PROJECTION_MAP);
            qb.appendWhere(ProjectFieldValue._ID + "=" + uri.getPathSegments().get(1));
            orderBy = TextUtils.isEmpty(sortOrder) ? ProjectFieldValue.DEFAULT_SORT_ORDER : sortOrder;
            break;
             
        default:
            throw new IllegalArgumentException("Unknown URI " + uri);
        }

        // Get the database and run the query
        SQLiteDatabase db = mOpenHelper.getReadableDatabase();
        Cursor c = qb.query(db, projection, selection, selectionArgs, null, null, orderBy);
        if (c instanceof  TrackingCursor) {
            ((TrackingCursor)c).setSelectionArgs(selectionArgs);
        }

        // Tell the cursor what uri to watch, so it knows when its source data changes
        c.setNotificationUri(getContext().getContentResolver(), uri);
        return c;
    }

    @Override
    public String getType(Uri uri) {
        switch (URI_MATCHER.match(uri)) {
        case Observation.OBSERVATIONS_URI_CODE:
            return Observation.CONTENT_TYPE;

        case Observation.OBSERVATION_ID_URI_CODE:
            return Observation.CONTENT_ITEM_TYPE;
            
        case Project.PROJECT_ID_URI_CODE:
            return Project.CONTENT_ITEM_TYPE;

        case ProjectObservation.PROJECT_OBSERVATION_ID_URI_CODE:
            return ProjectObservation.CONTENT_ITEM_TYPE;
            
        case ProjectField.PROJECT_FIELD_ID_URI_CODE:
            return ProjectField.CONTENT_ITEM_TYPE;
            
        case ProjectFieldValue.PROJECT_FIELD_VALUE_ID_URI_CODE:
            return ProjectFieldValue.CONTENT_ITEM_TYPE;
            
        default:
            throw new IllegalArgumentException("Unknown URI " + uri);
        }
    }

    @Override
    public Uri insert(Uri uri, ContentValues initialValues) {
        String tableName;
        Uri contentUri;
        switch (URI_MATCHER.match(uri)) {
        case Observation.OBSERVATIONS_URI_CODE:
            tableName = Observation.TABLE_NAME;
            contentUri = Observation.CONTENT_URI;
            break;
        case Observation.OBSERVATION_ID_URI_CODE:
            tableName = Observation.TABLE_NAME;
            contentUri = Observation.CONTENT_URI;
            break;
        case ObservationPhoto.OBSERVATION_PHOTOS_URI_CODE:
            tableName = ObservationPhoto.TABLE_NAME;
            contentUri = ObservationPhoto.CONTENT_URI;
            break;
        case ObservationPhoto.OBSERVATION_PHOTO_ID_URI_CODE:
            tableName = ObservationPhoto.TABLE_NAME;
            contentUri = ObservationPhoto.CONTENT_URI;
            break;
        case ObservationSound.OBSERVATION_SOUNDS_URI_CODE:
            tableName = ObservationSound.TABLE_NAME;
            contentUri = ObservationSound.CONTENT_URI;
            break;
         case ObservationSound.OBSERVATION_SOUND_ID_URI_CODE:
            tableName = ObservationSound.TABLE_NAME;
            contentUri = ObservationSound.CONTENT_URI;
            break;
        case Project.PROJECTS_URI_CODE:
            tableName = Project.TABLE_NAME;
            contentUri = Project.CONTENT_URI;
            break;
        case Project.PROJECT_ID_URI_CODE:
            tableName = Project.TABLE_NAME;
            contentUri = Project.CONTENT_URI;
            break;
        case ProjectObservation.PROJECT_OBSERVATIONS_URI_CODE:
            tableName = ProjectObservation.TABLE_NAME;
            contentUri = ProjectObservation.CONTENT_URI;
            break;
        case ProjectObservation.PROJECT_OBSERVATION_ID_URI_CODE:
            tableName = ProjectObservation.TABLE_NAME;
            contentUri = ProjectObservation.CONTENT_URI;
            break;
        case ProjectField.PROJECT_FIELDS_URI_CODE:
            tableName = ProjectField.TABLE_NAME;
            contentUri = ProjectField.CONTENT_URI;
            break;
        case ProjectField.PROJECT_FIELD_ID_URI_CODE:
            tableName = ProjectField.TABLE_NAME;
            contentUri = ProjectField.CONTENT_URI;
            break;
        case ProjectFieldValue.PROJECT_FIELD_VALUES_URI_CODE:
            tableName = ProjectFieldValue.TABLE_NAME;
            contentUri = ProjectFieldValue.CONTENT_URI;
            break;
        case ProjectFieldValue.PROJECT_FIELD_VALUE_ID_URI_CODE:
            tableName = ProjectFieldValue.TABLE_NAME;
            contentUri = ProjectFieldValue.CONTENT_URI;
            break;
            
        default:
            throw new IllegalArgumentException("Unknown URI " + uri);
        }

        ContentValues values;
        if (initialValues != null) {
            values = new ContentValues(initialValues);
        } else {
            values = new ContentValues();
        }

        Long now = Long.valueOf(System.currentTimeMillis());
        
        int uriCode = URI_MATCHER.match(uri);

        // Make sure that the fields are all set
        if  (values.containsKey(Observation._SYNCED_AT)) {
            // if synced at is being set, updated at should *always* match exactly
            values.put(Observation._UPDATED_AT, values.getAsLong(Observation._SYNCED_AT));
            values.put(Observation._CREATED_AT, values.getAsLong(Observation._SYNCED_AT));
        } else if ((uriCode != Project.PROJECTS_URI_CODE) && (uriCode != Project.PROJECT_ID_URI_CODE) &&
                (uriCode != ProjectObservation.PROJECT_OBSERVATIONS_URI_CODE) && (uriCode != ProjectObservation.PROJECT_OBSERVATION_ID_URI_CODE) &&
                (uriCode != ProjectField.PROJECT_FIELDS_URI_CODE) && (uriCode != ProjectField.PROJECT_FIELD_ID_URI_CODE) &&
                (uriCode != ObservationSound.OBSERVATION_SOUNDS_URI_CODE) && (uriCode != ObservationSound.OBSERVATION_SOUND_ID_URI_CODE)) {
            values.put(Observation._CREATED_AT, now);
            values.put(Observation.CREATED_AT, now);
            values.put(Observation._UPDATED_AT, now);
        }

        SQLiteDatabase db = mOpenHelper.getWritableDatabase();
        Logger.tag(TAG).debug("Insert: " + tableName + "; values: " + values.toString());
        long rowId = contentUri == Observation.CONTENT_URI ? insertObservation(db, values) : db.insertOrThrow(tableName, BaseColumns._ID, values);
        if (rowId >= 0) {
            Uri newUri = ContentUris.withAppendedId(contentUri, rowId);
            getContext().getContentResolver().notifyChange(newUri, null);
            return newUri;
        }

        throw new SQLException("Failed to insert row into " + uri);
    }

    /**
     * The highest local number of an observation since the app was started. Numbers start far above the IDs on the server,
     * because fields and projects of a new observation refer to its local number, in the same column as to an ID.
     */
    private static long sLastObservationId = FIRST_LOCAL_ID - 1;

    private static void rememberLastObservationId(SQLiteDatabase db) {
        try (Cursor c = db.rawQuery("SELECT MAX(_id) FROM " + Observation.TABLE_NAME, null)) {
            if (c.moveToFirst()) sLastObservationId = Math.max(sLastObservationId, c.getLong(0));
        }
    }

    /**
     * SQLite would give the number of a deleted observation to the next one. An upload or download that is still
     * working on the deleted one could then change or send the wrong observation.
     */
    private long insertObservation(SQLiteDatabase db, ContentValues values) {
        synchronized (ObservationEdits.class) {
            if (values.get(Observation._ID) == null) {
                rememberLastObservationId(db);
                values.put(Observation._ID, sLastObservationId + 1);
            }
            return db.insertOrThrow(Observation.TABLE_NAME, BaseColumns._ID, values);
        }
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        if (!GET_BEFORE_EDIT.equals(method)) return super.call(method, arg, extras);
        Bundle result = new Bundle();
        result.putString(BEFORE_EDIT, ObservationEdits.load(mOpenHelper.getWritableDatabase(), arg));
        return result;
    }

    @Override
    public int delete(Uri uri, String where, String[] whereArgs) {
        SQLiteDatabase db = mOpenHelper.getWritableDatabase();
        int count;
        String id;
        Uri contentUri;

        Logger.tag(TAG).debug("Delete: " + uri + "; where: " + (where != null ? where : "null") + "; whereArgs: " + (whereArgs != null ? whereArgs : "null"));

        switch (URI_MATCHER.match(uri)) {
        case Observation.OBSERVATIONS_URI_CODE:
            // TODO delete associated observation photos
            synchronized (ObservationEdits.class) {
                rememberLastObservationId(db);
                db.beginTransaction();
                try {
                    count = db.delete(Observation.TABLE_NAME, where, whereArgs);
                    ObservationEdits.clearDeleted(db);
                    db.setTransactionSuccessful();
                } finally {
                    db.endTransaction();
                }
            }
            contentUri = Observation.CONTENT_URI;
            break;
        case Observation.OBSERVATION_ID_URI_CODE:
            id = uri.getPathSegments().get(1);
            contentUri = Observation.CONTENT_URI;
            // Not while an upload is giving it its first ID
            synchronized (ObservationEdits.class) {
                rememberLastObservationId(db);
                db.beginTransaction();
                try {
                    boolean wasNew = isNew(db, id);
                    count = db.delete(Observation.TABLE_NAME, Observation._ID + "=" + id
                            + (!TextUtils.isEmpty(where) ? " AND (" + where + ')' : ""), whereArgs);
                    if (count > 0) ObservationEdits.clear(db, id);
                    if (count > 0 && wasNew) deleteFieldsOfNew(db, id);
                    db.setTransactionSuccessful();
                } finally {
                    db.endTransaction();
                }
            }
            if (count > 0) {
                delete(ObservationPhoto.CONTENT_URI, ObservationPhoto._OBSERVATION_ID + "=" + id, null);
                delete(ObservationSound.CONTENT_URI, ObservationSound._OBSERVATION_ID + "=" + id, null);
            }
            break;
        case ObservationPhoto.OBSERVATION_PHOTOS_URI_CODE:
            count = db.delete(ObservationPhoto.TABLE_NAME, where, whereArgs);
            contentUri = ObservationPhoto.CONTENT_URI;
            break;
        case ObservationPhoto.OBSERVATION_PHOTO_ID_URI_CODE:
            id = uri.getPathSegments().get(1);
            contentUri = ObservationPhoto.CONTENT_URI;
            count = db.delete(ObservationPhoto.TABLE_NAME, ObservationPhoto._ID + "=" + id
                    + (!TextUtils.isEmpty(where) ? " AND (" + where + ')' : ""), whereArgs);
            break;
        case ObservationSound.OBSERVATION_SOUNDS_URI_CODE:
            count = db.delete(ObservationSound.TABLE_NAME, where, whereArgs);
            contentUri = ObservationSound.CONTENT_URI;
            break;
        case ObservationSound.OBSERVATION_SOUND_ID_URI_CODE:
            id = uri.getPathSegments().get(1);
            contentUri = ObservationSound.CONTENT_URI;
            count = db.delete(ObservationSound.TABLE_NAME, ObservationSound._ID + "=" + id
                    + (!TextUtils.isEmpty(where) ? " AND (" + where + ')' : ""), whereArgs);
            break;
        case Project.PROJECTS_URI_CODE:
            count = db.delete(Project.TABLE_NAME, where, whereArgs);
            contentUri = Project.CONTENT_URI;
            break;
        case Project.PROJECT_ID_URI_CODE:
            id = uri.getPathSegments().get(1);
            contentUri = Project.CONTENT_URI;
            count = db.delete(Project.TABLE_NAME, Project._ID + "=" + id
                    + (!TextUtils.isEmpty(where) ? " AND (" + where + ')' : ""), whereArgs);
            break;
        case ProjectObservation.PROJECT_OBSERVATIONS_URI_CODE:
            count = db.delete(ProjectObservation.TABLE_NAME, where, whereArgs);
            contentUri = ProjectObservation.CONTENT_URI;
            break;
        case ProjectObservation.PROJECT_OBSERVATION_ID_URI_CODE:
            id = uri.getPathSegments().get(1);
            contentUri = ProjectObservation.CONTENT_URI;
            count = db.delete(ProjectObservation.TABLE_NAME, Project._ID + "=" + id
                    + (!TextUtils.isEmpty(where) ? " AND (" + where + ')' : ""), whereArgs);
            break;
        case ProjectField.PROJECT_FIELDS_URI_CODE:
            count = db.delete(ProjectField.TABLE_NAME, where, whereArgs);
            contentUri = ProjectField.CONTENT_URI;
            break;
        case ProjectField.PROJECT_FIELD_ID_URI_CODE:
            id = uri.getPathSegments().get(1);
            contentUri = ProjectField.CONTENT_URI;
            count = db.delete(ProjectField.TABLE_NAME, Project._ID + "=" + id
                    + (!TextUtils.isEmpty(where) ? " AND (" + where + ')' : ""), whereArgs);
            break;
        case ProjectFieldValue.PROJECT_FIELD_VALUES_URI_CODE:
            count = db.delete(ProjectFieldValue.TABLE_NAME, where, whereArgs);
            contentUri = ProjectFieldValue.CONTENT_URI;
            break;
        case ProjectFieldValue.PROJECT_FIELD_VALUE_ID_URI_CODE:
            id = uri.getPathSegments().get(1);
            contentUri = ProjectFieldValue.CONTENT_URI;
            count = db.delete(ProjectFieldValue.TABLE_NAME, Project._ID + "=" + id
                    + (!TextUtils.isEmpty(where) ? " AND (" + where + ')' : ""), whereArgs);
            break;
            
            
        default:
            throw new IllegalArgumentException("Unknown URI " + uri);
        }

        getContext().getContentResolver().notifyChange(uri, null);
        getContext().getContentResolver().notifyChange(contentUri, null);
        return count;
    }
    
    // Deletes photo files from local storage. Probably not a good idea, but leaving 
    // it here for now in case we want to bring it back as an option
    private void deleteAssociatedImages(String where) {
        Cursor c = query(ObservationPhoto.CONTENT_URI, 
                new String[] {ObservationPhoto._ID, ObservationPhoto._PHOTO_ID}, 
                where, 
                null, 
                null);
        if (c.getCount() == 0) return;
        BetterCursor bc;
        ArrayList<Integer> photoIds = new ArrayList<Integer>();
        c.moveToFirst();
        while (!c.isAfterLast()) {
            bc = new BetterCursor(c);
            photoIds.add(bc.getInt(ObservationPhoto._PHOTO_ID));
            c.moveToNext();
        }
        String photoWhere = MediaStore.Images.ImageColumns._ID+" IN ("+StringUtils.join(photoIds, ",")+")";
        getContext().getContentResolver().delete(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, 
                photoWhere, 
                null);
    }

    /** Keeps the synced version of an observation when its first edit since then is saved */
    private void rememberBeforeEdit(SQLiteDatabase db, String id) {
        try (Cursor c = db.query(Observation.TABLE_NAME, Observation.PROJECTION, Observation._ID + "=" + id, null, null, null, null)) {
            if (!c.moveToFirst()) return;
            Observation saved = new Observation(c);
            if (!saved.hasUnsyncedEdits()) ObservationEdits.save(db, id, ObservationEdits.fields(saved).toString());
        }
    }

    /** Doesn't have an ID from the server yet. Its projects and fields refer to the local number then. */
    private static boolean isNew(SQLiteDatabase db, String id) {
        try (Cursor c = db.query(Observation.TABLE_NAME, new String[]{Observation._ID}, "_id = ? AND id IS NULL", new String[]{id}, null, null, null)) {
            return c.moveToFirst();
        }
    }

    /** So that they can't end up with another observation that gets this number, or has it as its ID on the server */
    private static void deleteFieldsOfNew(SQLiteDatabase db, String id) {
        String[] args = {id};
        boolean shared;
        try (Cursor c = db.query(Observation.TABLE_NAME, new String[]{Observation._ID}, "id = ?", args, null, null, null)) {
            shared = c.moveToFirst();
        }
        if (!shared) {
            db.delete(ProjectFieldValue.TABLE_NAME, "observation_id = ?", args);
            db.delete(ProjectObservation.TABLE_NAME, "observation_id = ?", args);
            return;
        }
        // Only possible for an observation from before FIRST_LOCAL_ID. What is still to be uploaded could be of either one.
        // Set it aside under a number that no observation has, so that it is neither sent to the wrong one nor deleted.
        // A field with an ID was downloaded, so it belongs to the other one.
        ContentValues cv = new ContentValues();
        cv.put("observation_id", -Long.parseLong(id));
        db.update(ProjectFieldValue.TABLE_NAME, cv, "observation_id = ? AND id IS NULL AND (_synced_at IS NULL OR _updated_at > _synced_at)", args);
        db.update(ProjectObservation.TABLE_NAME, cv, "observation_id = ? AND is_new = 1", args);
    }

    @Override
    public int update(Uri uri, ContentValues values, String where, String[] whereArgs) {
        SQLiteDatabase db = mOpenHelper.getWritableDatabase();
        int count;
        String id;
        Uri contentUri;
        
        int uriCode = URI_MATCHER.match(uri);

        boolean isEdit = false;
        boolean isSynced = false;
        String beforeEdit = values.getAsString(BEFORE_EDIT);
        values.remove(BEFORE_EDIT);

        if (values.containsKey(DO_NOT_CHANGE_UPDATE_TIME) && values.getAsBoolean(DO_NOT_CHANGE_UPDATE_TIME)) {
            // Do not update the _UPDATED_AT / _SYNCED_AT fields
            Logger.tag(TAG).debug("Update " + uri + ": " + values + ":" + whereArgs + " - Not changing update time");
            values.remove(DO_NOT_CHANGE_UPDATE_TIME);
        } else if  (values.containsKey(Observation._SYNCED_AT)) {
            // if synced at is being set, updated at should *always* match exactly
            values.put(Observation._UPDATED_AT, values.getAsLong(Observation._SYNCED_AT));
            isSynced = true;
        } else if ((uriCode != Project.PROJECTS_URI_CODE) && (uriCode != Project.PROJECT_ID_URI_CODE) &&
                (uriCode != ProjectObservation.PROJECT_OBSERVATIONS_URI_CODE) && (uriCode != ProjectObservation.PROJECT_OBSERVATION_ID_URI_CODE) &&
                (uriCode != ProjectField.PROJECT_FIELDS_URI_CODE) && (uriCode != ProjectField.PROJECT_FIELD_ID_URI_CODE) &&
                (uriCode != ObservationSound.OBSERVATION_SOUNDS_URI_CODE) && (uriCode != ObservationSound.OBSERVATION_SOUND_ID_URI_CODE)) {
            values.put(Observation._UPDATED_AT, System.currentTimeMillis());
            isEdit = true;
        }

        Logger.tag(TAG).debug("Update " + uri + ": " + values + ":" + whereArgs);

        switch (URI_MATCHER.match(uri)) {
        case Observation.OBSERVATIONS_URI_CODE:
            count = db.update(Observation.TABLE_NAME, values, where, whereArgs);
            contentUri = Observation.CONTENT_URI;
            break;
        case Observation.OBSERVATION_ID_URI_CODE:
            id = uri.getPathSegments().get(1);
            contentUri = Observation.CONTENT_URI;
            // The first ID and the rows that refer to it are saved together, or not at all
            synchronized (ObservationEdits.class) {
                db.beginTransaction();
                try {
                    boolean wasNew = values.get(Observation.ID) != null && isNew(db, id);
                    if (isEdit) {
                        rememberBeforeEdit(db, id);
                        // The editor may have been opened before the upload that gave the observation its ID
                        if (values.containsKey(Observation.ID) && values.get(Observation.ID) == null) values.remove(Observation.ID);
                    }
                    count = db.update(Observation.TABLE_NAME, values, Observation._ID + "=" + id
                            + (!TextUtils.isEmpty(where) ? " AND (" + where + ')' : ""), whereArgs);
                    if (count > 0 && isSynced) {
                        ObservationEdits.clear(db, id);
                    } else if (count > 0 && beforeEdit != null) {
                        ObservationEdits.save(db, id, beforeEdit);
                    } else if (count > 0 && !isEdit) {
                        ObservationEdits.takeServerValues(db, id, values);
                    }
                    Logger.tag(TAG).debug("Update " + Observation.TABLE_NAME + "; " + count + ": " + values.toString());

                    if (count > 0 && values.containsKey(Observation.ID)) {
                        // update foreign key in observation_photos
                        ContentValues cv = new ContentValues();
                        cv.put(ObservationPhoto.OBSERVATION_ID, values.getAsInteger(Observation.ID));
                        int count2 = db.update(ObservationPhoto.TABLE_NAME, cv, ObservationPhoto._OBSERVATION_ID + "=" + id, null);
                        Logger.tag(TAG).debug("Update " + ObservationPhoto.TABLE_NAME + "; " + cv.toString() + ", for _observation_id=" + id + " ==> " + count2);

                        // update foreign key in observation_sounds
                        cv = new ContentValues();
                        cv.put(ObservationSound.OBSERVATION_ID, values.getAsInteger(Observation.ID));
                        count2 = db.update(ObservationSound.TABLE_NAME, cv, ObservationSound._OBSERVATION_ID + "=" + id, null);
                        Logger.tag(TAG).debug("Update " + ObservationSound.TABLE_NAME + "; " + cv.toString() + ", for _observation_id=" + id + " ==> " + count2);
                    }


                    // update foreign key in project_observations / project_field_values. Once the observation has its ID, rows
                    // with this number would belong to another one.
                    if ((count > 0) && wasNew) {
                        ContentValues cv = new ContentValues();
                        cv.put(ProjectObservation.OBSERVATION_ID, values.getAsInteger(Observation.ID));
                        Logger.tag(TAG).debug("Update project observation from " + id + " to " + values.getAsInteger(Observation.ID));
                        db.update(ProjectObservation.TABLE_NAME, cv, ProjectObservation.OBSERVATION_ID + "=" + id, null);

                        cv = new ContentValues();
                        cv.put(ProjectFieldValue.OBSERVATION_ID, values.getAsInteger(Observation.ID));
                        db.update(ProjectFieldValue.TABLE_NAME, cv, ProjectFieldValue.OBSERVATION_ID + "=" + id, null);
                    }
                    db.setTransactionSuccessful();
                } finally {
                    db.endTransaction();
                }
            }

            break;
        case ObservationPhoto.OBSERVATION_PHOTOS_URI_CODE:
            count = db.update(ObservationPhoto.TABLE_NAME, values, where, whereArgs);
            contentUri = ObservationPhoto.CONTENT_URI;
            break;
        case ObservationPhoto.OBSERVATION_PHOTO_ID_URI_CODE:
            id = uri.getPathSegments().get(1);
            contentUri = ObservationPhoto.CONTENT_URI;
            Logger.tag(TAG).debug("Update " + ObservationPhoto.TABLE_NAME + "; " + values.toString());
            count = db.update(ObservationPhoto.TABLE_NAME, values, ObservationPhoto._ID + "=" + id
                    + (!TextUtils.isEmpty(where) ? " AND (" + where + ')' : ""), whereArgs);
            break;
        case ObservationSound.OBSERVATION_SOUNDS_URI_CODE:
            count = db.update(ObservationSound.TABLE_NAME, values, where, whereArgs);
            contentUri = ObservationSound.CONTENT_URI;
            break;
        case ObservationSound.OBSERVATION_SOUND_ID_URI_CODE:
            id = uri.getPathSegments().get(1);
            contentUri = ObservationSound.CONTENT_URI;
            Logger.tag(TAG).debug("Update " + ObservationSound.TABLE_NAME + "; " + values.toString());
            count = db.update(ObservationSound.TABLE_NAME, values, ObservationSound._ID + "=" + id
                    + (!TextUtils.isEmpty(where) ? " AND (" + where + ')' : ""), whereArgs);
            break;
        case Project.PROJECTS_URI_CODE:
            count = db.update(Project.TABLE_NAME, values, where, whereArgs);
            contentUri = Project.CONTENT_URI;
            break;
        case Project.PROJECT_ID_URI_CODE:
            id = uri.getPathSegments().get(1);
            contentUri = Project.CONTENT_URI;
            count = db.update(Project.TABLE_NAME, values, Project._ID + "=" + id
                    + (!TextUtils.isEmpty(where) ? " AND (" + where + ')' : ""), whereArgs);
            break;
        case ProjectObservation.PROJECT_OBSERVATIONS_URI_CODE:
            count = db.update(ProjectObservation.TABLE_NAME, values, where, whereArgs);
            contentUri = ProjectObservation.CONTENT_URI;
            break;
        case ProjectObservation.PROJECT_OBSERVATION_ID_URI_CODE:
            id = uri.getPathSegments().get(1);
            contentUri = ProjectObservation.CONTENT_URI;
            count = db.update(ProjectObservation.TABLE_NAME, values, ProjectObservation._ID + "=" + id
                    + (!TextUtils.isEmpty(where) ? " AND (" + where + ')' : ""), whereArgs);
            break;
        case ProjectField.PROJECT_FIELDS_URI_CODE:
            count = db.update(ProjectField.TABLE_NAME, values, where, whereArgs);
            contentUri = ProjectField.CONTENT_URI;
            break;
        case ProjectField.PROJECT_FIELD_ID_URI_CODE:
            id = uri.getPathSegments().get(1);
            contentUri = ProjectField.CONTENT_URI;
            count = db.update(ProjectField.TABLE_NAME, values, ProjectField._ID + "=" + id
                    + (!TextUtils.isEmpty(where) ? " AND (" + where + ')' : ""), whereArgs);
            break;
        case ProjectFieldValue.PROJECT_FIELD_VALUES_URI_CODE:
            count = db.update(ProjectFieldValue.TABLE_NAME, values, where, whereArgs);
            contentUri = ProjectFieldValue.CONTENT_URI;
            break;
        case ProjectFieldValue.PROJECT_FIELD_VALUE_ID_URI_CODE:
            id = uri.getPathSegments().get(1);
            contentUri = ProjectFieldValue.CONTENT_URI;
            count = db.update(ProjectFieldValue.TABLE_NAME, values, ProjectFieldValue._ID + "=" + id
                    + (!TextUtils.isEmpty(where) ? " AND (" + where + ')' : ""), whereArgs);
            break;
 
        default:
            throw new IllegalArgumentException("Unknown URI " + uri);
        }
        
        getContext().getContentResolver().notifyChange(uri, null);
        getContext().getContentResolver().notifyChange(contentUri, null);
        return count;
    }
}
