package org.inaturalist.android;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;

import com.livefront.bridge.Bridge;

/**
 * Bridge keeps the saved state of every screen in memory and in one preferences file until it is
 * told to clear it. Adding identifications opens and closes many screens, so without this the
 * saved state of every finished screen piles up until the app runs out of memory.
 *
 * State is only dropped for screens that can't come back: an activity that is finishing, or a page
 * that was removed. Rotation, and Android destroying a background activity, keep their state.
 */
public class SavedStateCleaner implements Application.ActivityLifecycleCallbacks {

    /** Must be called after Bridge.initialize: Bridge decides first whether clearing is allowed. */
    public static void register(Application application) {
        application.registerActivityLifecycleCallbacks(new SavedStateCleaner());
    }

    static boolean canDiscard(boolean activityFinishing, boolean pageRemoved, boolean pageMayReturn) {
        return activityFinishing || (pageRemoved && !pageMayReturn);
    }

    @Override
    public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle savedInstanceState) {
        if (!(activity instanceof FragmentActivity)) return;

        ((FragmentActivity) activity).getSupportFragmentManager().registerFragmentLifecycleCallbacks(
                new FragmentManager.FragmentLifecycleCallbacks() {
                    @Override
                    public void onFragmentDestroyed(@NonNull FragmentManager fm, @NonNull Fragment fragment) {
                        // The observation editor's pager restores a page's state when swiping back to it
                        boolean mayReturn = fragment instanceof ObservationEditor;
                        if (canDiscard(activity.isFinishing(), fragment.isRemoving(), mayReturn)) {
                            Bridge.clear(fragment);
                        }
                    }
                }, true);
    }

    @Override
    public void onActivityDestroyed(@NonNull Activity activity) {
        if (canDiscard(activity.isFinishing(), false, false)) Bridge.clear(activity);
    }

    @Override public void onActivityStarted(@NonNull Activity activity) { }
    @Override public void onActivityResumed(@NonNull Activity activity) { }
    @Override public void onActivityPaused(@NonNull Activity activity) { }
    @Override public void onActivityStopped(@NonNull Activity activity) { }
    @Override public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle outState) { }
}
