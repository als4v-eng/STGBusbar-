package com.busbar.search;

import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.webkit.WebView;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {

    /** Safe-area insets in CSS pixels (read by PdfPrintPlugin.insets). */
    public static volatile float insT = 0, insB = 0, insL = 0, insR = 0;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(PdfPrintPlugin.class);
        super.onCreate(savedInstanceState);

        // Edge to edge: the page is drawn under the status bar and the navigation bar,
        // both transparent, like Facebook, WhatsApp and other full-screen apps.
        final Window w = getWindow();
        WindowCompat.setDecorFitsSystemWindows(w, false);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) {
            w.setNavigationBarContrastEnforced(false);
        }

        ViewCompat.setOnApplyWindowInsetsListener(w.getDecorView(), new androidx.core.view.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsetsCompat onApplyWindowInsets(View v, WindowInsetsCompat insets) {
                Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
                Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
                float d = getResources().getDisplayMetrics().density;
                int kb = ime.bottom > bars.bottom ? ime.bottom : 0;
                insT = bars.top / d;
                if (insT <= 0 && !getResources().getConfiguration().isScreenRound()) {
                    // some devices report no top inset although the page is drawn under the status bar
                    int rid = getResources().getIdentifier("status_bar_height", "dimen", "android");
                    if (rid > 0 && (getWindow().getAttributes().flags & android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN) == 0) {
                        insT = getResources().getDimensionPixelSize(rid) / d;
                    }
                }
                insL = bars.left / d;
                insR = bars.right / d;
                insB = kb > 0 ? 0 : bars.bottom / d;
                if (kb == 0 && bars.bottom <= 0) {
                    // some devices report no bottom inset although the 3-button bar covers the page
                    int sid = getResources().getIdentifier("config_showNavigationBar", "bool", "android");
                    int nid = getResources().getIdentifier("navigation_bar_height", "dimen", "android");
                    if (nid > 0 && sid > 0 && getResources().getBoolean(sid)) {
                        insB = getResources().getDimensionPixelSize(nid) / d;
                    }
                }
                try {
                    if (getBridge() != null) {
                        WebView wv = getBridge().getWebView();
                        if (wv != null) {
                            ViewGroup.LayoutParams lp = wv.getLayoutParams();
                            if (lp instanceof ViewGroup.MarginLayoutParams) {
                                ViewGroup.MarginLayoutParams mp = (ViewGroup.MarginLayoutParams) lp;
                                if (mp.bottomMargin != kb) {
                                    mp.bottomMargin = kb;
                                    wv.setLayoutParams(mp);
                                }
                            }
                            wv.evaluateJavascript("window.bbIns&&window.bbIns(" + insT + "," + insB + "," + insL + "," + insR + ")", null);
                        }
                    }
                } catch (Exception e) { }
                return ViewCompat.onApplyWindowInsets(v, insets);
            }
        });
        ViewCompat.requestApplyInsets(w.getDecorView());
    }
}
