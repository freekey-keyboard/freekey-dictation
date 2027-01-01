package org.freekey.dictation;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.provider.Settings;

/**
 * Draws nothing: FreeKey shows this app's page in its own menu. Only the app that will use the microphone can ask for it,
 * and only it can ask the system to remove itself without holding a permission for every app, so FreeKey opens this.
 */
public final class Ask extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        // Only FreeKey may ask: another app could pop these questions at will. Before Android 14 the caller is unknown.
        if (Build.VERSION.SDK_INT >= 34 && getPackageManager().checkSignatures(Process.myUid(), getLaunchedFromUid())
                != PackageManager.SIGNATURE_MATCH) {
            finish();
            return;
        }
        if (getIntent().getBooleanExtra("uninstall", false)) {
            startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + getPackageName())));
            finish();
        } else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            finish();
        } else if (state == null) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        if (results.length == 0) { finish(); return; } // the question was dismissed, not answered
        boolean refused = results[0] != PackageManager.PERMISSION_GRANTED;
        // Refused for good, Android no longer asks: its page for this app can still allow it.
        if (refused && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO))
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
        finish();
    }
}
