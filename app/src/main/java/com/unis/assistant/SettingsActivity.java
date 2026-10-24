package com.unis.assistant;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Assistant settings opened from Android's digital-assistant settings screen.
 */
public class SettingsActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        int padding = (int) (20 * getResources().getDisplayMetrics().density);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(padding, padding, padding, padding);

        TextView title = new TextView(this);
        title.setText("UNIS assistant settings");
        title.setTextSize(22);
        layout.addView(title);

        TextView description = new TextView(this);
        description.setText(
                "To receive private call approval notifications, enter the owner app token " +
                "configured on your UNIS backend. It is stored encrypted on this device."
        );
        LinearLayout.LayoutParams descriptionParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        descriptionParams.topMargin = padding / 2;
        layout.addView(description, descriptionParams);

        EditText tokenInput = new EditText(this);
        tokenInput.setHint("Owner app token (32+ characters)");
        tokenInput.setSingleLine(true);
        tokenInput.setInputType(
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
        );
        LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        inputParams.topMargin = padding / 2;
        layout.addView(tokenInput, inputParams);

        Button saveButton = new Button(this);
        saveButton.setText("Save owner token");
        layout.addView(saveButton);
        saveButton.setOnClickListener(view -> {
            if (!BackendConfigurationStore.setOwnerAppToken(this, tokenInput.getText().toString())) {
                Toast.makeText(this, "Enter a valid token of at least 32 characters.", Toast.LENGTH_LONG)
                        .show();
                return;
            }
            tokenInput.setText("");
            saveButton.setEnabled(false);
            TwilioCallPushClient.INSTANCE.refreshRegistration(this, (success, detail) -> {
                saveButton.setEnabled(true);
                if (success) {
                    TwilioCallPushClient.INSTANCE.fetchPendingMessages(this);
                    Toast.makeText(this, "Owner call notifications enrolled securely.", Toast.LENGTH_LONG)
                            .show();
                } else {
                    Toast.makeText(
                            this,
                            "Owner token saved, but device registration failed: " + detail,
                            Toast.LENGTH_LONG
                    ).show();
                }
                return kotlin.Unit.INSTANCE;
            });
        });

        Button clearButton = new Button(this);
        clearButton.setText("Remove owner enrollment");
        layout.addView(clearButton);
        clearButton.setOnClickListener(view -> {
            clearButton.setEnabled(false);
            TwilioCallPushClient.INSTANCE.unregisterDevice(this, (success, detail) -> {
                if (success) {
                    BackendConfigurationStore.clearOwnerAppToken(this);
                    Toast.makeText(this, "Owner call notification enrollment removed.", Toast.LENGTH_LONG)
                            .show();
                } else {
                    clearButton.setEnabled(true);
                    Toast.makeText(this, "Could not remove owner enrollment: " + detail, Toast.LENGTH_LONG)
                            .show();
                }
                return kotlin.Unit.INSTANCE;
            });
        });

        setContentView(layout);
    }
}
