package net.kzxiv.notify.client;


import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.pm.PackageManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.os.Build;
import android.os.Bundle;
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceManager;
import android.preference.PreferenceScreen;
import android.provider.Settings;
import android.widget.Toast;

public class ConfigurationActivity extends PreferenceActivity
{
    private static final int REQUEST_TEST_NOTIFICATION_PERMISSION = 1;

    protected void onCreate(Bundle savedInstanceState)
    {
        super.onCreate(savedInstanceState);

        PreferenceManager.setDefaultValues(this, R.xml.preferences, false);
        addPreferencesFromResource(R.xml.preferences);

        if (!isNotificationListenerEnabled()) {
            Toast.makeText(this, R.string.notification_access_required, Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        }

        Preference manageDenylistButton = findPreference(getString(R.string.key_manage_denylist));
        manageDenylistButton.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(Preference preference) {
                startActivity(new Intent(ConfigurationActivity.this, AppPickerActivity.class));
                return true;
            }
        });

    }
    public boolean onPreferenceTreeClick(PreferenceScreen preferenceScreen, Preference preference)
    {
        if (getString(R.string.key_send).equals(preference.getKey()))
        {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    REQUEST_TEST_NOTIFICATION_PERMISSION);
            }
            else
            {
                sendTestNotification();
            }
            return true;
        }

        return super.onPreferenceTreeClick(preferenceScreen, preference);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults)
    {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_TEST_NOTIFICATION_PERMISSION
            && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED)
        {
            sendTestNotification();
        }
    }

    private void sendTestNotification()
    {
        String channelId = "notifikator";
        Resources res = getResources();
        NotificationManager mgr = (NotificationManager) getSystemService(Service.NOTIFICATION_SERVICE);
        Notification.Builder nb = new Notification.Builder(this);

        nb.setContentTitle(res.getString(R.string.notification_title));
        nb.setContentText(res.getString(R.string.notification_text));
        nb.setSmallIcon(R.drawable.mask);

        BitmapDrawable largeIconDrawable = (BitmapDrawable) res.getDrawable(R.drawable.icon);
        Bitmap largeIconBitmap = largeIconDrawable.getBitmap();
        nb.setLargeIcon(largeIconBitmap);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
        {
            NotificationChannel channel = new NotificationChannel(channelId, channelId, NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("");
            channel.enableLights(true);
            channel.setLightColor(Color.GREEN);
            channel.enableVibration(false);
            mgr.createNotificationChannel(channel);
            nb.setChannelId(channelId);
        }

        mgr.notify(0, nb.build());
    }

    private boolean isNotificationListenerEnabled()
    {
        String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        if (flat == null)
            return false;
        ComponentName component = new ComponentName(this, NotificationService.class);
        return flat.contains(component.flattenToString());
    }
}
