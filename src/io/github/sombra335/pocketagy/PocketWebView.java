package io.github.sombra335.pocketagy;

import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.view.inputmethod.InputContentInfo;
import android.webkit.WebView;

/**
 * Rich-content WebView subclass for Pocket AGY:
 * 1. Advertises image MIME types to Android soft keyboards (Samsung Keyboard, Gboard, SwiftKey)
 *    via EditorInfo.contentMimeTypes and intercepts InputConnection.commitContent() for direct
 *    screenshot / image / GIF paste into the composer.
 * 2. Enforces desktop PC Enter behavior (Enter = Send, Shift+Enter = New Line) across both
 *    Samsung DeX hardware keyboards and Android soft keyboards — completely thread-safe
 *    (never calls WebView.getUrl() from InputConnectionHandlerThread).
 */
public class PocketWebView extends WebView {

    public interface OnCommitImageListener {
        void onCommitImage(Uri uri, String mimeType, InputContentInfo info);
    }

    private static final String[] IMAGE_MIMES = new String[] {
        "image/png", "image/jpeg", "image/webp", "image/gif", "image/*"
    };

    private OnCommitImageListener commitImageListener;
    // Updated strictly on the UI thread; read safely from InputConnectionHandlerThread.
    private volatile boolean workspaceUrlActive = false;

    public PocketWebView(Context context) {
        super(context);
    }

    public void setOnCommitImageListener(OnCommitImageListener listener) {
        this.commitImageListener = listener;
    }

    public void setWorkspaceUrl(String url) {
        workspaceUrlActive = isWorkspaceUrlString(url);
    }

    @Override
    public void loadUrl(String url) {
        setWorkspaceUrl(url);
        super.loadUrl(url);
    }

    private static boolean isWorkspaceUrlString(String u) {
        if (u == null) return false;
        return u.startsWith("http://127.0.0.1")
            || u.startsWith("http://localhost")
            || u.startsWith("https://antigravity.google.com");
    }

    private static boolean isEnterKeyCode(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER;
    }

    private boolean handleEnterKeyEvent(KeyEvent event) {
        if (event == null || !workspaceUrlActive) return false;
        if (!isEnterKeyCode(event.getKeyCode())) return false;
        if (event.isCtrlPressed() || event.isAltPressed() || event.isMetaPressed()) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            if (event.getRepeatCount() == 0) {
                dispatchEnterToJs(event.isShiftPressed());
            }
            return true;
        }
        return event.getAction() == KeyEvent.ACTION_UP;
    }

    private void dispatchEnterToJs(final boolean isShift) {
        post(() -> evaluateJavascript(
            "window.__pocketAgyKeyEnter && window.__pocketAgyKeyEnter(" + isShift + ");",
            null
        ));
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (handleEnterKeyEvent(event)) {
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
        InputConnection ic = super.onCreateInputConnection(outAttrs);
        if (ic == null) return null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1 && outAttrs != null) {
            outAttrs.contentMimeTypes = IMAGE_MIMES;
        }
        return new InputConnectionWrapper(ic, false) {
            @Override
            public boolean sendKeyEvent(KeyEvent event) {
                if (handleEnterKeyEvent(event)) {
                    return true;
                }
                return super.sendKeyEvent(event);
            }

            @Override
            public boolean commitText(CharSequence text, int newCursorPosition) {
                if (workspaceUrlActive && text != null && text.length() == 1 && text.charAt(0) == '\n') {
                    dispatchEnterToJs(false);
                    return true;
                }
                return super.commitText(text, newCursorPosition);
            }

            @Override
            public boolean performEditorAction(int editorAction) {
                if (workspaceUrlActive && (editorAction == EditorInfo.IME_ACTION_SEND
                        || editorAction == EditorInfo.IME_ACTION_GO
                        || editorAction == EditorInfo.IME_ACTION_DONE)) {
                    dispatchEnterToJs(false);
                    return true;
                }
                return super.performEditorAction(editorAction);
            }

            @Override
            public boolean commitContent(InputContentInfo inputContentInfo, int flags, Bundle opts) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1
                        && inputContentInfo != null && commitImageListener != null) {
                    if ((flags & InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION) != 0) {
                        try {
                            inputContentInfo.requestPermission();
                        } catch (Exception e) {
                            return false;
                        }
                    }
                    Uri uri = inputContentInfo.getContentUri();
                    String mime = "image/png";
                    if (inputContentInfo.getDescription() != null
                            && inputContentInfo.getDescription().getMimeTypeCount() > 0) {
                        String m = inputContentInfo.getDescription().getMimeType(0);
                        if (m != null && !m.isEmpty()) mime = m;
                    }
                    if (uri != null) {
                        commitImageListener.onCommitImage(uri, mime, inputContentInfo);
                        return true;
                    }
                }
                return super.commitContent(inputContentInfo, flags, opts);
            }
        };
    }
}
