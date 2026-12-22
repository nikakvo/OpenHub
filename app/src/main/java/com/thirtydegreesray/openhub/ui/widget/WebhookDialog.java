package com.thirtydegreesray.openhub.ui.widget;

import android.view.LayoutInflater;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.textfield.TextInputLayout;
import com.google.gson.JsonObject;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.ui.activity.base.BaseActivity;
import com.thirtydegreesray.openhub.util.EdgeToEdge;
import com.thirtydegreesray.openhub.util.Webhooks;

import java.util.ArrayList;
import java.util.List;

/**
 * A new webhook, or changes to one: address, secret, form of the payload, events, active.
 * Stays open with what was typed until the caller closes it, that is until GitHub accepted.
 */
public final class WebhookDialog {

    public interface Save {
        void save(@NonNull Webhooks.Form form, @NonNull AlertDialog dialog);
    }

    private final BaseActivity<?> activity;
    @Nullable private final JsonObject hook;
    private final List<String> events = new ArrayList<>();
    private RadioButton someEvents;

    private WebhookDialog(@NonNull BaseActivity<?> activity, @Nullable JsonObject hook) {
        this.activity = activity;
        this.hook = hook;
    }

    /** @param hook GitHub's answer for the webhook to change, null for a new one */
    public static void show(@NonNull BaseActivity<?> activity, @Nullable JsonObject hook, @NonNull Save save) {
        new WebhookDialog(activity, hook).show(save);
    }

    private void show(@NonNull Save save) {
        AlertDialog.Builder builder = new ScreenDialog.Builder(activity);
        View view = LayoutInflater.from(builder.getContext()).inflate(R.layout.dialog_webhook, null);
        TextInputLayout urlLayout = view.findViewById(R.id.hook_url_layout);
        EditText url = view.findViewById(R.id.hook_url);
        EditText secret = view.findViewById(R.id.hook_secret);
        RadioButton json = view.findViewById(R.id.hook_type_json);
        RadioButton form = view.findViewById(R.id.hook_type_form);
        RadioButton onlyPush = view.findViewById(R.id.hook_events_push);
        RadioButton allEvents = view.findViewById(R.id.hook_events_all);
        someEvents = view.findViewById(R.id.hook_events_some);
        CheckBox verify = view.findViewById(R.id.hook_verify);
        View verifyNote = view.findViewById(R.id.hook_verify_note);
        CheckBox active = view.findViewById(R.id.hook_active);

        Webhooks.Form old = hook == null ? new Webhooks.Form() : Webhooks.form(hook);
        url.setText(old.url);
        (old.json ? json : form).setChecked(true);
        verify.setChecked(old.verify);
        verifyNote.setVisibility(old.verify ? View.GONE : View.VISIBLE);
        active.setChecked(old.active);
        ((TextView) view.findViewById(R.id.hook_secret_note)).setText(hook == null ? R.string.webhooks_secret_note
                : Webhooks.hasSecret(hook) ? R.string.webhooks_secret_set : R.string.webhooks_secret_none);
        events.addAll(old.events);
        if (events.contains("*")) {
            allEvents.setChecked(true);
        } else if (events.size() == 1 && events.contains("push")) {
            onlyPush.setChecked(true);
        } else {
            someEvents.setChecked(true);
            showCount();
        }
        verify.setOnCheckedChangeListener((button, checked) ->
                verifyNote.setVisibility(checked ? View.GONE : View.VISIBLE));
        someEvents.setOnClickListener(v -> chooseEvents());

        AlertDialog dialog = builder
                .setTitle(hook == null ? R.string.webhooks_add : R.string.webhooks_edit)
                .setView(view)
                .setPositiveButton(hook == null ? R.string.webhooks_add : R.string.save, null)
                .setNegativeButton(R.string.cancel, null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            Webhooks.Form filled = new Webhooks.Form();
            filled.url = url.getText().toString().trim();
            filled.secret = secret.getText().toString();
            filled.json = json.isChecked();
            filled.verify = verify.isChecked();
            filled.active = active.isChecked();
            filled.events.clear();
            if (allEvents.isChecked()) filled.events.add("*");
            else if (onlyPush.isChecked()) filled.events.add("push");
            else filled.events.addAll(events);
            urlLayout.setError(Webhooks.isUrl(filled.url) ? null : activity.getString(R.string.webhooks_bad_url));
            if (!Webhooks.isUrl(filled.url)) return;
            if (filled.events.isEmpty() || (!allEvents.isChecked() && filled.events.contains("*"))) {
                chooseEvents();
                return;
            }
            save.save(filled, dialog);
        }));
        if (dialog.getWindow() != null) EdgeToEdge.dialogAboveKeyboard(dialog.getWindow());
        dialog.show();
    }

    private void showCount() {
        someEvents.setText(events.isEmpty() ? activity.getString(R.string.webhooks_choose)
                : activity.getString(R.string.webhooks_chosen, events.size()));
    }

    private void chooseEvents() {
        events.remove("*");
        // events of this webhook that the app does not know stay in the list
        List<String> names = Webhooks.eventNames(events);
        boolean[] checked = new boolean[names.size()];
        for (int i = 0; i < checked.length; i++) checked[i] = events.contains(names.get(i));
        new ScreenDialog.Builder(activity)
                .setTitle(R.string.webhooks_which_events)
                .setMultiChoiceItems(names.toArray(new String[0]), checked, (d, which, on) -> checked[which] = on)
                .setPositiveButton(R.string.ok, (d, w) -> {
                    events.clear();
                    for (int i = 0; i < checked.length; i++) if (checked[i]) events.add(names.get(i));
                    showCount();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
