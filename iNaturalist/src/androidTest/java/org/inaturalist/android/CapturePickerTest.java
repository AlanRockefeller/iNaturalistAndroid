package org.inaturalist.android;

import static org.junit.Assert.assertEquals;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import androidx.test.core.app.ActivityScenario;
import java.sql.Timestamp;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;

/** Exercise the editor dialogs without creating a record or starting an upload. */
public class CapturePickerTest {
    private Bundle args(String key, boolean hasValue) {
        Bundle args = new Bundle();
        args.putString("zone", "Asia/Kathmandu");
        args.putBoolean("hasValue", hasValue);
        args.putSerializable(key, new Timestamp(1797880057123L));
        return args;
    }

    @Test public void confirmUnchangedTimeAndDate() {
        AtomicInteger edits = new AtomicInteger();
        try (ActivityScenario<AboutActivity> scenario = ActivityScenario.launch(AboutActivity.class)) {
            scenario.onActivity(activity -> {
                ObservationEditor.TimePickerFragment time = new ObservationEditor.TimePickerFragment();
                time.setArguments(args("time", true));
                time.setOnTimeSetListener((view, hour, minute) -> edits.incrementAndGet());
                time.showNow(activity.getSupportFragmentManager(), "time");
                TimePickerDialog dialog = (TimePickerDialog) time.requireDialog();
                dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            });
            scenario.onActivity(activity -> {
                ObservationEditor.DatePickerFragment date = new ObservationEditor.DatePickerFragment();
                date.setArguments(args("date", true));
                date.setOnDateSetListener((view, year, month, day) -> edits.incrementAndGet());
                date.showNow(activity.getSupportFragmentManager(), "date");
                DatePickerDialog dialog = (DatePickerDialog) date.requireDialog();
                dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            });
        }
        assertEquals(0, edits.get());
    }

    @Test public void changedAndPreviouslyEmptyTimesAreEdits() {
        AtomicInteger edits = new AtomicInteger();
        try (ActivityScenario<AboutActivity> scenario = ActivityScenario.launch(AboutActivity.class)) {
            for (boolean existing : new boolean[]{true, false}) {
                scenario.onActivity(activity -> {
                    ObservationEditor.TimePickerFragment time = new ObservationEditor.TimePickerFragment();
                    time.setArguments(args("time", existing));
                    time.setOnTimeSetListener((view, hour, minute) -> edits.incrementAndGet());
                    time.showNow(activity.getSupportFragmentManager(), "time");
                    TimePickerDialog dialog = (TimePickerDialog) time.requireDialog();
                    if (existing) dialog.updateTime(0, 51);
                    dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
                });
            }
        }
        assertEquals(2, edits.get());
    }
}
