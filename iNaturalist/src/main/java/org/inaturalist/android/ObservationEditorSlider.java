package org.inaturalist.android;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentStatePagerAdapter;
import androidx.viewpager.widget.PagerAdapter;
import androidx.viewpager.widget.ViewPager;

import org.tinylog.Logger;

import java.util.HashMap;
import java.util.Map;

public class ObservationEditorSlider extends AppCompatActivity {
    private static final String TAG = "ObservationEditorSlider";
    private ViewPager mPager;
    private PagerAdapter mPagerAdapter;

    Map<Integer, Fragment> mFragmentsByPositions = new HashMap<>();
    int mLastPosition = 0;
    private INaturalistApp mApp;


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.obs_editor_slider);

        // Instantiate a ViewPager and a PagerAdapter.
        mPager = (ViewPager) findViewById(R.id.pager);
        mPagerAdapter = new ScreenSlidePagerAdapter(getSupportFragmentManager());
        if (mPagerAdapter.getCount() == 0) {
            // Don't leave the chosen species behind for the next observation that is opened
            ((INaturalistApp) getApplicationContext()).setServiceResult(ObservationEditor.TAXON, null);
            Toast.makeText(getApplicationContext(), R.string.couldnt_open_observation, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        mPager.setAdapter(mPagerAdapter);
        mPager.setCurrentItem(mLastPosition);
        // Predictive Back can finish the activity without calling Activity.onBackPressed.
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                Fragment current = mFragmentsByPositions.get(mPager.getCurrentItem());
                if (current instanceof ObservationEditor) ((ObservationEditor) current).onBack();
            }
        });

        mApp = (INaturalistApp) getApplicationContext();

        mPager.clearOnPageChangeListeners();
        mPager.addOnPageChangeListener(new ViewPager.OnPageChangeListener() {
            @Override
            public void onPageScrolled(int position, float positionOffset, int positionOffsetPixels) {
            }

            @Override
            public void onPageSelected(int position) {
                ObservationEditor fragment = (ObservationEditor) mFragmentsByPositions.get(mLastPosition);

                if (fragment != null) {
                    // Tell the fragment it needs to save current observation
                    fragment.saveObservation();
                }

                mLastPosition = position;
            }

            @Override
            public void onPageScrollStateChanged(int state) {
            }
        });
    }

    private class ScreenSlidePagerAdapter extends FragmentStatePagerAdapter {
        private Cursor mCursor = null;

        public ScreenSlidePagerAdapter(FragmentManager fm) {
            super(fm);

            if ((getIntent().getAction() == Intent.ACTION_INSERT) ||
                    (getIntent().getAction() == Intent.ACTION_SEND) ||
                    (getIntent().getAction() == Intent.ACTION_SEND_MULTIPLE)) {
                // New observation / share image to iNat
                return;
            }

            SharedPreferences prefs = getSharedPreferences("iNaturalistPreferences", Activity.MODE_PRIVATE);
            String login = prefs.getString("username", null);
            String conditions = "(_synced_at IS NULL";
            if (login != null) {
                conditions += " OR user_login = '" + login + "'";
            }
            conditions += ") AND (is_deleted = 0 OR is_deleted is NULL)"; // Don't show deleted observations

            mCursor = getContentResolver().query(Observation.CONTENT_URI, Observation.PROJECTION,
                    conditions, null, Observation.DEFAULT_SORT_ORDER);


            // Find initial position according to the URI the activity was launched with
            Uri uri = getIntent().getData();
            mLastPosition = ObservationUtils.findRow(mCursor, Observation._ID, Long.parseLong(uri.getLastPathSegment()));
            if (mLastPosition == -1) {
                // Not in the list, e.g. saved under a previous username: open it on its own, never another one
                Logger.tag(TAG).error("Observation is not in the list: " + uri);
                mCursor.close();
                mCursor = getContentResolver().query(uri, Observation.PROJECTION, "is_deleted = 0 OR is_deleted IS NULL", null, null);
                mLastPosition = 0;
            }
        }

        @Override
        public Object instantiateItem(android.view.ViewGroup container, int position) {
            Fragment page = (Fragment) super.instantiateItem(container, position);
            // getItem isn't called for fragments restored after activity recreation.
            mFragmentsByPositions.put(position, page);
            return page;
        }

        @Override
        public Fragment getItem(int position) {
            Fragment fragment = new ObservationEditor();

            Bundle args = new Bundle();
            if (mCursor != null) {
                mCursor.moveToPosition(position);
                Observation obs = new Observation(mCursor);
                args.putString(ObservationEditor.OBS_URI, obs.getUri().toString());
            } else if ((getIntent().getAction() != Intent.ACTION_SEND) &&
                    (getIntent().getAction() != Intent.ACTION_SEND_MULTIPLE)) {
                args.putString(ObservationEditor.OBS_URI, getIntent().getData().toString());
            }

            Logger.tag(TAG).error("getItem: " + position + ": " + args.getString(ObservationEditor.OBS_URI));
            fragment.setArguments(args);


            return fragment;
        }

        @Override
        public int getCount() {
            return mCursor != null ? mCursor.getCount() : 1;
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        mApp.onRequestPermissionsResult(requestCode, permissions, grantResults);
    }
}
