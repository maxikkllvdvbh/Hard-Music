package ru.hardloschka.hardmusic;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.media.app.NotificationCompat.MediaStyle;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;

public class MusicPlaybackService extends Service {
    public static final String ACTION_METADATA = "ru.hardloschka.hardmusic.METADATA";
    public static final String ACTION_PLAY = "ru.hardloschka.hardmusic.PLAY";
    public static final String ACTION_PAUSE = "ru.hardloschka.hardmusic.PAUSE";
    private static final String CHANNEL = "hard_music_playback";
    private static final int NOTIFICATION_ID = 41;
    private MediaSessionCompat session;
    private String title = "Hard Music";
    private String artist = "Выбери свой трек";
    private boolean playing;

    @Override public void onCreate() {
        super.onCreate();
        createChannel();
        session = new MediaSessionCompat(this, "HardMusicSession");
        session.setFlags(MediaSessionCompat.FLAG_HANDLES_MEDIA_BUTTONS | MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setCallback(new MediaSessionCompat.Callback() {
            @Override public void onPlay() { MainActivity.dispatchMediaAction("play"); }
            @Override public void onPause() { MainActivity.dispatchMediaAction("pause"); }
            @Override public void onSkipToNext() { MainActivity.dispatchMediaAction("next"); }
            @Override public void onSkipToPrevious() { MainActivity.dispatchMediaAction("previous"); }
        });
        session.setActive(true);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            String action = intent.getAction();
            if (ACTION_METADATA.equals(action)) {
                title = intent.getStringExtra("title");
                artist = intent.getStringExtra("artist");
                if (title == null) title = "Hard Music";
                if (artist == null) artist = "";
                updateMetadata();
            } else if (ACTION_PLAY.equals(action)) {
                playing = true;
                updateState();
                startAsForeground();
            } else if (ACTION_PAUSE.equals(action)) {
                playing = false;
                updateState();
                stopForeground(false);
            }
        }
        return START_NOT_STICKY;
    }

    private void updateMetadata() {
        session.setMetadata(new MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, artist)
            .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, "Hard Music")
            .build());
        updateNotification();
    }

    private void updateState() {
        long state = playing ? PlaybackStateCompat.STATE_PLAYING : PlaybackStateCompat.STATE_PAUSED;
        session.setPlaybackState(new PlaybackStateCompat.Builder()
            .setActions(PlaybackStateCompat.ACTION_PLAY | PlaybackStateCompat.ACTION_PAUSE | PlaybackStateCompat.ACTION_PLAY_PAUSE | PlaybackStateCompat.ACTION_SKIP_TO_NEXT | PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS)
            .setState(state, PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, playing ? 1f : 0f)
            .build());
        updateNotification();
    }

    private void startAsForeground() {
        Notification notification = buildNotification();
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        else startForeground(NOTIFICATION_ID, notification);
    }

    private void updateNotification() {
        if (playing) {
            NotificationManager manager = getSystemService(NotificationManager.class);
            manager.notify(NOTIFICATION_ID, buildNotification());
        }
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent content = PendingIntent.getActivity(this, 1, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title)
            .setContentText(artist)
            .setContentIntent(content)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setOngoing(playing)
            .addAction(new NotificationCompat.Action(android.R.drawable.ic_media_previous, "Предыдущий", mediaIntent("previous", 2)))
            .addAction(new NotificationCompat.Action(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play, playing ? "Пауза" : "Играть", mediaIntent(playing ? "pause" : "play", 3)))
            .addAction(new NotificationCompat.Action(android.R.drawable.ic_media_next, "Следующий", mediaIntent("next", 4)))
            .setStyle(new MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0, 1, 2))
            .build();
    }

    private PendingIntent mediaIntent(String action, int request) {
        Intent intent = new Intent(this, MediaActionReceiver.class);
        intent.setAction("ru.hardloschka.hardmusic.MEDIA_" + action.toUpperCase());
        return PendingIntent.getBroadcast(this, request, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL, "Управление музыкой", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Управление воспроизведением Hard Music");
            getSystemService(NotificationManager.class).createNotificationChannel(channel);
        }
    }

    @Override public void onDestroy() {
        if (session != null) { session.setActive(false); session.release(); }
        super.onDestroy();
    }

    @Nullable @Override public IBinder onBind(Intent intent) { return null; }
}