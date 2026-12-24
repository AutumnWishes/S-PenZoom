package dev.penzoom;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** Keep the original launcher component for existing home-screen shortcuts. */
public final class Launch extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        startActivity(new Intent(this,Setup.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        finish();
    }
}
