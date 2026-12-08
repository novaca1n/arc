package dev.novacain.arc.screenclips.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.media.projection.MediaProjectionConfig;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;

import com.novacain.arc.sdk.PluginAssets;
import com.novacain.arc.sdk.components.PluginActivityDelegate;
import com.novacain.arc.sdk.components.PluginAssetsAware;

import java.util.Locale;

import dev.novacain.arc.screenclips.logic.ClipStrings;
import dev.novacain.arc.screenclips.service.ClipServiceDelegate;

/**
 * Activity delegate hosted by `PluginActivityProxy` to request overlay & MediaProjection consent.
 */
public final class CaptureActivityDelegate implements PluginActivityDelegate, PluginAssetsAware {
    private static final String PLUGIN_ID = "dev.novacain.arc.screen-clips";
    private static final String SERVICE_PROXY_CLASS = "com.novacain.arc.proxy.PluginServiceProxy";
    private static final String EXTRA_PLUGIN_ID = "com.novacain.arc.extra.PLUGIN_ID";
    private static final String EXTRA_COMPONENT_CLASS = "com.novacain.arc.extra.COMPONENT_CLASS";

    private static final int OVERLAY_SETTINGS = 1;
    private static final int PROJECTION_CONSENT = 2;

    private PluginAssets assets;
    private ClipStrings strings;

    @Override
    public void attachAssets(PluginAssets assets) {
        this.assets = assets;
    }

    @Override
    public void onCreate(Activity host, Bundle savedInstanceState) {
        strings = ClipStrings.load(assets, Locale.getDefault());
        if (savedInstanceState != null) return;
        if (Settings.canDrawOverlays(host)) {
            requestCapture(host);
        } else {
            new AlertDialog.Builder(host, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle(strings.get("overlay_title"))
                    .setMessage(strings.get("overlay_reason"))
                    .setPositiveButton(strings.get("open_settings"), (dialog, button) ->
                            host.startActivityForResult(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.fromParts("package", host.getPackageName(), null)), OVERLAY_SETTINGS))
                    .setNegativeButton(strings.get("cancel"), (dialog, button) -> host.finish())
                    .setOnCancelListener(dialog -> host.finish())
                    .show();
        }
    }

    private void requestCapture(Activity host) {
        MediaProjectionManager manager = host.getSystemService(MediaProjectionManager.class);
        if (manager == null) {
            host.finish();
            return;
        }
        host.startActivityForResult(
                manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay()),
                PROJECTION_CONSENT
        );
    }

    @Override
    public void onActivityResult(Activity host, int requestCode, int resultCode, Intent data) {
        if (requestCode == OVERLAY_SETTINGS && Settings.canDrawOverlays(host)) {
            requestCapture(host);
            return;
        }
        if (requestCode == PROJECTION_CONSENT && resultCode == Activity.RESULT_OK && data != null) {
            Intent serviceIntent = new Intent()
                    .setClassName(host.getPackageName(), SERVICE_PROXY_CLASS)
                    .putExtra(EXTRA_PLUGIN_ID, PLUGIN_ID)
                    .putExtra(EXTRA_COMPONENT_CLASS, ClipServiceDelegate.class.getName())
                    .putExtra(ClipServiceDelegate.EXTRA_CONSENT, data);
            host.startForegroundService(serviceIntent);
        }
        host.finish();
    }
}
