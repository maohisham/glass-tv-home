package com.gathin.tvhome;

import android.inputmethodservice.InputMethodService;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

/**
 * A keyboard with nothing to show: when it is the TV's selected keyboard, it hands the focused app's text field
 * to {@link ImeTyper}, so text typed from Home Assistant lands in any app, including ones that draw their own
 * screen (YouTube). It draws no keys, so the remote can't type with it; switch back to the usual keyboard in
 * Settings when you want one. It never logs what is typed.
 */
public class GlassKeyboardService extends InputMethodService {
    private final ImeTyper.Field field = new ImeTyper.Field() {
        @Override
        public boolean replaceAll(String text) {
            InputConnection ic = getCurrentInputConnection();
            if (ic == null) return false;
            ic.beginBatchEdit();
            try {
                ic.finishComposingText();
                // Select everything, then replace it: works in fields that ignore a huge delete.
                ic.performContextMenuAction(android.R.id.selectAll);
                ic.deleteSurroundingText(100000, 100000);
                return ic.commitText(text, 1);
            } finally {
                ic.endBatchEdit();
            }
        }

        @Override
        public boolean deleteBack(int count) {
            InputConnection ic = getCurrentInputConnection();
            if (ic == null) return false;
            // Backspace key presses work where deleteSurroundingText is ignored (apps that draw their own screen).
            boolean ok = true;
            for (int i = 0; i < count && ok; i++) ok = key(ic, KeyEvent.KEYCODE_DEL);
            return ok;
        }

        @Override
        public boolean commit(String text) {
            InputConnection ic = getCurrentInputConnection();
            return ic != null && ic.commitText(text, 1);
        }

        @Override
        public boolean enter() {
            InputConnection ic = getCurrentInputConnection();
            if (ic == null) return false;
            EditorInfo info = getCurrentInputEditorInfo();
            int action = info == null ? EditorInfo.IME_ACTION_NONE
                    : info.imeOptions & EditorInfo.IME_MASK_ACTION;
            boolean multiLine = info != null
                    && (info.inputType & android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0;
            if (!multiLine && action != EditorInfo.IME_ACTION_NONE
                    && action != EditorInfo.IME_ACTION_UNSPECIFIED
                    && ic.performEditorAction(action)) {
                return true;
            }
            return key(ic, KeyEvent.KEYCODE_ENTER);
        }

        @Override
        public boolean back() {
            InputConnection ic = getCurrentInputConnection();
            return ic != null && key(ic, KeyEvent.KEYCODE_BACK);
        }

        private boolean key(InputConnection ic, int code) {
            boolean down = ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
            boolean up = ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
            return down && up;
        }
    };

    @Override
    public boolean onEvaluateInputViewShown() {
        return false; // no keys on screen
    }

    @Override
    public View onCreateInputView() {
        return null;
    }

    @Override
    public void onStartInput(EditorInfo attribute, boolean restarting) {
        super.onStartInput(attribute, restarting);
        // Not used for password fields, so a keystroke meant for the screen never goes into one by this route.
        boolean password = attribute != null && isPassword(attribute.inputType);
        if (password) ImeTyper.detach(null);
        else ImeTyper.attach(field);
    }

    @Override
    public void onFinishInput() {
        super.onFinishInput();
        ImeTyper.detach(field);
    }

    @Override
    public void onDestroy() {
        ImeTyper.detach(field);
        super.onDestroy();
    }

    private static boolean isPassword(int inputType) {
        int cls = inputType & android.text.InputType.TYPE_MASK_CLASS;
        int variation = inputType & android.text.InputType.TYPE_MASK_VARIATION;
        if (cls == android.text.InputType.TYPE_CLASS_TEXT) {
            return variation == android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                    || variation == android.text.InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
                    || variation == android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD;
        }
        return cls == android.text.InputType.TYPE_CLASS_NUMBER
                && variation == android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD;
    }
}
