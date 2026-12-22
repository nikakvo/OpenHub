package com.thirtydegreesray.openhub.ui.widget;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.thirtydegreesray.openhub.R;
import com.thirtydegreesray.openhub.util.CommentDrafts;

/**
 * A dialog to write Markdown with Write / Preview, optionally with a one-line title
 * and a choice (e.g. Comment / Approve / Request changes, or the merge method).
 * Used for pull request comments, reviews, editing and merging.
 */
public final class ComposeDialog {

    public interface Callback {
        void onDone(int choice, @NonNull String title, @NonNull String body);
    }

    private ComposeDialog() {
    }

    public static final class Builder {
        private final Context context;
        private CharSequence dialogTitle;
        @Nullable private String repoFullName;
        @Nullable private CharSequence[] choices;
        @Nullable private String[] choiceTitles;
        @Nullable private String[] choiceBodies;
        private int choice;
        @Nullable private CharSequence titleHint;
        @Nullable private String titleText;
        private CharSequence bodyHint = "";
        @Nullable private String bodyText;
        private CharSequence positive;
        private boolean bodyRequired;
        /** choices whose body may stay empty although the body is required otherwise */
        @Nullable private boolean[] bodyOptional;
        @Nullable private Callback callback;
        @Nullable private CharSequence header;
        @Nullable private CharSequence insertLabel;
        @Nullable private String insertText;
        private boolean noBody;
        private boolean savedReplies = true;
        @Nullable private CharSequence checkLabel;
        private boolean checkDefault;
        @Nullable private boolean[] checkResult;
        @Nullable private AttachFlow attachFlow;
        @Nullable private String draftKey;

        public Builder(@NonNull Context context) {
            this.context = context;
            this.positive = context.getString(R.string.ok);
        }

        public Builder title(@NonNull CharSequence title) { this.dialogTitle = title; return this; }
        public Builder repo(@Nullable String fullName) { this.repoFullName = fullName; return this; }
        public Builder choices(@NonNull CharSequence[] choices, int selected) {
            this.choices = choices;
            this.choice = selected;
            return this;
        }
        /**
         * Title and text for each choice; choosing another one brings them in as long as the
         * user has not written something else. A choice whose title is null has no texts: the
         * fields are hidden.
         */
        public Builder choiceTexts(@NonNull String[] titles, @NonNull String[] bodies) {
            this.choiceTitles = titles;
            this.choiceBodies = bodies;
            return this;
        }
        public Builder titleField(@NonNull CharSequence hint, @Nullable String text) {
            this.titleHint = hint;
            this.titleText = text;
            return this;
        }
        public Builder body(@NonNull CharSequence hint, @Nullable String text) {
            this.bodyHint = hint;
            this.bodyText = text;
            return this;
        }
        public Builder bodyRequired(boolean required, @Nullable boolean[] optionalForChoice) {
            this.bodyRequired = required;
            this.bodyOptional = optionalForChoice;
            return this;
        }
        public Builder positive(@NonNull CharSequence label) { this.positive = label; return this; }
        public Builder callback(@NonNull Callback callback) { this.callback = callback; return this; }
        /** Monospace text above the editor, e.g. the lines of code being commented. */
        public Builder header(@Nullable CharSequence text) { this.header = text; return this; }
        /** A third button that inserts text at the cursor without closing the dialog. */
        public Builder insertAction(@NonNull CharSequence label, @NonNull String text) {
            this.insertLabel = label;
            this.insertText = text;
            return this;
        }

        /** The paperclip "Attach image or video" in the editor (repositories you can write to). */
        /**
         * Keeps the unsent text under this key ({@link CommentDrafts}): saved while typing,
         * shown again next time when no text is given, removed when it is sent.
         */
        public Builder draft(@Nullable String key) {
            this.draftKey = key;
            return this;
        }

        public Builder attach(@Nullable AttachFlow flow) {
            this.attachFlow = flow;
            return this;
        }

        /** Without the button for saved replies (a saved reply itself is being written). */
        public Builder noSavedReplies() {
            this.savedReplies = false;
            return this;
        }

        /** No text editor: only the choice, the title (if any) and the check box. */
        public Builder noBody() {
            this.noBody = true;
            return this;
        }
        /** A check box under the editor; its state is written to {@code result[0]} before the callback. */
        public Builder checkbox(@NonNull CharSequence label, boolean checked, @NonNull boolean[] result) {
            this.checkLabel = label;
            this.checkDefault = checked;
            this.checkResult = result;
            return this;
        }

        private static void replace(@NonNull android.widget.EditText edit, @Nullable String old, @Nullable String text) {
            if (edit.getText().toString().equals(old == null ? "" : old)) edit.setText(text);
        }

        public void show() {
            View view = LayoutInflater.from(new ScreenDialog.Builder(context).getContext()).inflate(R.layout.dialog_pr_compose, null);
            RadioGroup group = view.findViewById(R.id.choice_group);
            TextInputLayout titleLayout = view.findViewById(R.id.title_layout);
            TextInputEditText titleEdit = view.findViewById(R.id.title_edit);
            MarkdownWritePreview editor = new MarkdownWritePreview(view, repoFullName);
            editor.setHint(bodyHint);
            if (bodyText == null && draftKey != null) bodyText = CommentDrafts.get(context, draftKey);
            if (bodyText != null) {
                editor.getEditText().setText(bodyText);
                // the cursor after the text (a quote or a mention is followed by the answer)
                editor.getEditText().setSelection(editor.getEditText().length());
            }
            if (attachFlow != null && !noBody) editor.enableAttach(attachFlow);
            if (savedReplies && !noBody) editor.enableSavedReplies();
            boolean[] sent = {false};
            if (draftKey != null && !noBody) {
                CommentDrafts.save(context, draftKey, bodyText); // a quote added to the draft counts too
                editor.getEditText().addTextChangedListener(new android.text.TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence t, int a, int b, int c) { }
                    @Override public void onTextChanged(CharSequence t, int a, int b, int c) { }
                    @Override
                    public void afterTextChanged(android.text.Editable text) {
                        if (!sent[0]) CommentDrafts.save(context, draftKey, text.toString());
                    }
                });
            }

            if (choices != null) {
                group.setVisibility(View.VISIBLE);
                for (int i = 0; i < choices.length; i++) {
                    RadioButton button = new RadioButton(view.getContext());
                    button.setId(View.generateViewId());
                    button.setText(choices[i]);
                    button.setTag(i);
                    group.addView(button);
                    if (i == choice) button.setChecked(true);
                }
            }
            if (header != null) {
                TextView headerView = view.findViewById(R.id.compose_header);
                headerView.setText(header);
                headerView.setVisibility(View.VISIBLE);
                // longer than its 6 lines: scroll inside the box instead of ending in "..."
                headerView.setEllipsize(null);
                headerView.setVerticalScrollBarEnabled(true);
                headerView.setMovementMethod(new android.text.method.ScrollingMovementMethod());
            }
            if (noBody) view.findViewById(R.id.compose_body).setVisibility(View.GONE);
            android.widget.CheckBox check = view.findViewById(R.id.compose_check);
            if (checkLabel != null) {
                check.setText(checkLabel);
                check.setChecked(checkDefault);
                check.setVisibility(View.VISIBLE);
            }
            if (titleHint != null) {
                titleLayout.setVisibility(View.VISIBLE);
                titleLayout.setHint(titleHint);
                if (titleText != null) titleEdit.setText(titleText);
            }

            if (choices != null && choiceTitles != null && choiceBodies != null) {
                int[] before = {choice};
                group.setOnCheckedChangeListener((g, id) -> {
                    View checked = g.findViewById(id);
                    if (checked == null) return;
                    int now = (int) checked.getTag();
                    boolean texts = choiceTitles[now] != null;
                    titleLayout.setVisibility(texts ? View.VISIBLE : View.GONE);
                    view.findViewById(R.id.compose_body).setVisibility(texts ? View.VISIBLE : View.GONE);
                    if (!texts) return;
                    replace(titleEdit, choiceTitles[before[0]], choiceTitles[now]);
                    replace(editor.getEditText(), choiceBodies[before[0]], choiceBodies[now]);
                    before[0] = now;
                });
                if (choiceTitles[choice] == null) {
                    titleLayout.setVisibility(View.GONE);
                    view.findViewById(R.id.compose_body).setVisibility(View.GONE);
                }
            }

            AlertDialog.Builder builder = new ScreenDialog.Builder(context)
                    .setTitle(dialogTitle)
                    .setView(view)
                    .setPositiveButton(positive, null)
                    .setNegativeButton(R.string.cancel, null);
            if (insertLabel != null) builder.setNeutralButton(insertLabel, null);
            AlertDialog dialog = builder.create();
            dialog.setOnShowListener(d -> {
                if (insertLabel != null) {
                    dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                        editor.showWrite();
                        android.text.Editable text = editor.getEditText().getText();
                        if (text == null) return;
                        int at = Math.max(0, editor.getEditText().getSelectionStart());
                        String insert = insertText;
                        if (at > 0 && text.charAt(at - 1) != '\n') insert = "\n" + insert;
                        text.insert(at, insert);
                        editor.getEditText().requestFocus();
                    });
                }
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                    int selected = 0;
                    if (choices != null) {
                        View checked = group.findViewById(group.getCheckedRadioButtonId());
                        selected = checked == null ? 0 : (int) checked.getTag();
                    }
                    String title = titleEdit.getText() == null ? "" : titleEdit.getText().toString().trim();
                    String body = editor.getText().trim();
                    if (titleHint != null && titleLayout.getVisibility() == View.VISIBLE && title.isEmpty()) {
                        titleLayout.setError(context.getString(R.string.field_required));
                        return;
                    }
                    boolean optional = bodyOptional != null && selected < bodyOptional.length && bodyOptional[selected];
                    if (bodyRequired && !noBody && !optional && body.isEmpty()) {
                        editor.showWrite();
                        editor.getEditText().setError(context.getString(R.string.field_required));
                        return;
                    }
                    if (checkResult != null && checkResult.length > 0) checkResult[0] = check.isChecked();
                    sent[0] = true;
                    CommentDrafts.remove(context, draftKey);
                    dialog.dismiss();
                    if (callback != null) callback.onDone(selected, title, body);
                });
            });
            dialog.setOnDismissListener(d -> editor.dispose());
            if (dialog.getWindow() != null) {
                com.thirtydegreesray.openhub.util.EdgeToEdge.dialogAboveKeyboard(dialog.getWindow());
            }
            dialog.show();
        }
    }
}
