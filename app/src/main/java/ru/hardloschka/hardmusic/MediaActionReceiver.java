package ru.hardloschka.hardmusic;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class MediaActionReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        String action = intent.getAction();
        if (action.endsWith("MEDIA_PLAY")) MainActivity.dispatchMediaAction("play");
        else if (action.endsWith("MEDIA_PAUSE")) MainActivity.dispatchMediaAction("pause");
        else if (action.endsWith("MEDIA_NEXT")) MainActivity.dispatchMediaAction("next");
        else if (action.endsWith("MEDIA_PREVIOUS")) MainActivity.dispatchMediaAction("previous");
    }
}