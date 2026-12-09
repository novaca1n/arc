package dev.novacain.arc.sidekey.overlay;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.provider.MediaStore;
import android.view.KeyEvent;

import java.util.function.Consumer;

import dev.novacain.arc.sidekey.logic.SideKeyRinger;
import dev.novacain.arc.sidekey.logic.SideKeyStrings;
import dev.novacain.arc.sidekey.prefs.SideKeyConfig;

/**
 * Executes remapped side-key actions inside SystemUI without root/su per press.
 */
public final class SideKeyActions {
    public static final class Feedback {
        public final String message;
        public final String icon;

        public Feedback(String message, String icon) {
            this.message = message;
            this.icon = icon;
        }
    }

    private final Context context;
    private final SideKeyTorch torch;

    public SideKeyActions(Context context, Handler main) {
        this.context = context;
        // CameraManagerGlobal is shared with the host's Face Unlock startup.
        // Leave the camera service alone until the user actually invokes Flashlight.
        torch = new SideKeyTorch(listener -> observeTorch(context, main, listener),
                timeout -> main.postDelayed(timeout, 1000L));
    }

    private static SideKeyTorch.Control observeTorch(
            Context context, Handler main, Consumer<SideKeyTorch.Mode> listener
    ) throws Exception {
        CameraManager camera = context.getSystemService(CameraManager.class);
        if (camera == null) return null;
        for (String id : camera.getCameraIdList()) {
            CameraCharacteristics c = camera.getCameraCharacteristics(id);
            if (!Boolean.TRUE.equals(c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE))
                    || !Integer.valueOf(CameraCharacteristics.LENS_FACING_BACK)
                            .equals(c.get(CameraCharacteristics.LENS_FACING))) {
                continue;
            }
            camera.registerTorchCallback(new CameraManager.TorchCallback() {
                @Override
                public void onTorchModeChanged(String cameraId, boolean on) {
                    if (id.equals(cameraId)) listener.accept(on ? SideKeyTorch.Mode.ON : SideKeyTorch.Mode.OFF);
                }

                @Override
                public void onTorchModeUnavailable(String cameraId) {
                    if (id.equals(cameraId)) listener.accept(SideKeyTorch.Mode.UNAVAILABLE);
                }
            }, main);
            return enabled -> camera.setTorchMode(id, enabled);
        }
        return null;
    }

    void toggleTorch(Consumer<Feedback> onResult) {
        torch.toggle(result -> onResult.accept(new Feedback(switch (result) {
            case ON -> SideKeyStrings.t("Flashlight on", "Фонарик включён");
            case OFF -> SideKeyStrings.t("Flashlight off", "Фонарик выключен");
            case UNAVAILABLE -> SideKeyStrings.t("Flashlight unavailable", "Фонарик недоступен");
        }, switch (result) {
            case ON -> "torch_on";
            case OFF -> "torch_off";
            case UNAVAILABLE -> "error";
        })));
    }

    void cancelPendingTorch() {
        torch.cancelPending();
    }

    public Feedback perform(String action, String app) throws Exception {
        AudioManager audio = context.getSystemService(AudioManager.class);
        return switch (action) {
            case "media" -> {
                boolean playing = isMediaPlaying();
                if (audio != null) {
                    audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
                    audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
                }
                yield playing
                        ? new Feedback(SideKeyStrings.t("Pause", "Пауза"), "media_pause")
                        : new Feedback(SideKeyStrings.t("Play", "Воспроизвести"), "media_play");
            }
            case "ringer" -> {
                if (audio == null) {
                    yield new Feedback(SideKeyStrings.t("Sound mode unavailable", "Режим звука недоступен"), "error");
                }
                int current = audio.getRingerMode();
                int mode = current == AudioManager.RINGER_MODE_NORMAL
                        ? AudioManager.RINGER_MODE_VIBRATE
                        : current == AudioManager.RINGER_MODE_VIBRATE
                                ? AudioManager.RINGER_MODE_SILENT
                                : AudioManager.RINGER_MODE_NORMAL;
                audio.setRingerMode(mode);
                int actual = audio.getRingerMode();
                String label = actual == AudioManager.RINGER_MODE_NORMAL
                        ? SideKeyStrings.t("Ring", "Звук")
                        : actual == AudioManager.RINGER_MODE_VIBRATE
                                ? SideKeyStrings.t("Vibrate", "Вибрация")
                                : actual == AudioManager.RINGER_MODE_SILENT
                                        ? SideKeyStrings.t("Silent", "Без звука")
                                        : SideKeyStrings.t("Sound mode unavailable", "Режим звука недоступен");
                yield new Feedback(label, SideKeyRinger.ringerIcon(actual));
            }
            case "camera" -> {
                KeyguardManager km = context.getSystemService(KeyguardManager.class);
                boolean locked = km != null && km.isKeyguardLocked();
                start(new Intent(locked
                        ? MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE
                        : MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA));
                yield new Feedback(SideKeyStrings.t("Camera", "Камера"), action);
            }
            case "screen_clips", "app" -> {
                KeyguardManager km = context.getSystemService(KeyguardManager.class);
                if (km != null && km.isKeyguardLocked()) {
                    yield new Feedback(SideKeyStrings.t("Unlock your phone", "Разблокируйте телефон"), action);
                }
                boolean screenClips = "screen_clips".equals(action);
                if (screenClips) {
                    Intent proxyIntent = new Intent()
                            .setClassName("com.novacain.arc", "com.novacain.arc.proxy.PluginActivityProxy")
                            .putExtra("com.novacain.arc.extra.PLUGIN_ID", "dev.novacain.arc.screen-clips")
                            .putExtra("com.novacain.arc.extra.COMPONENT_CLASS", "dev.novacain.arc.screenclips.ui.CaptureActivityDelegate");
                    if (context.getPackageManager().resolveActivity(proxyIntent, 0) != null) {
                        start(proxyIntent);
                        yield new Feedback("Screen Clips", action);
                    }
                }
                String pkg = screenClips ? SideKeyConfig.SCREEN_CLIPS_PACKAGE : (app == null ? "" : app);
                Intent launch = context.getPackageManager().getLaunchIntentForPackage(pkg);
                if (launch == null) {
                    yield screenClips
                            ? new Feedback(SideKeyStrings.t("Screen Clips is not installed", "Screen Clips не установлен"), action)
                            : new Feedback(SideKeyStrings.t("App unavailable", "Приложение недоступно"), action);
                }
                start(launch);
                CharSequence label = context.getPackageManager()
                        .getApplicationLabel(context.getPackageManager().getApplicationInfo(pkg, 0));
                yield new Feedback(label.toString(), action);
            }
            default -> new Feedback("", action);
        };
    }

    private boolean isMediaPlaying() {
        try {
            MediaSessionManager manager = context.getSystemService(MediaSessionManager.class);
            return manager != null && manager.getActiveSessions(null).stream().anyMatch(session -> {
                PlaybackState state = session.getPlaybackState();
                return state != null && state.getState() == PlaybackState.STATE_PLAYING;
            });
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private void start(Intent intent) {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
