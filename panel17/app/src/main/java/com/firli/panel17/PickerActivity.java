package com.firli.panel17;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.database.Cursor;
import android.os.Bundle;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.widget.Toast;

/** Android 17 otomatis memakai pemilih kontak baru untuk ACTION_PICK (targetSdk 37). */
public class PickerActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) return;
        try {
            startActivityForResult(new Intent(Intent.ACTION_PICK, Phone.CONTENT_URI), 1);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Pemilih kontak tidak tersedia", Toast.LENGTH_SHORT).show();
            finish();
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (result == RESULT_OK && data != null && data.getData() != null) {
            try (Cursor c = getContentResolver().query(data.getData(),
                    new String[]{Phone.NUMBER}, null, null, null)) {
                if (c != null && c.moveToFirst()) {
                    getSystemService(ClipboardManager.class)
                            .setPrimaryClip(ClipData.newPlainText("nomor", c.getString(0)));
                    Toast.makeText(this, "Nomor disalin", Toast.LENGTH_SHORT).show();
                }
            }
        }
        finish();
    }
}
