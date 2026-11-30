package io.github.weizuo909.suixintheatre;

import android.content.Intent;
import android.speech.RecognizerIntent;
import java.util.ArrayList;
import java.util.List;
import android.os.Bundle;

/** Hands TV remote speech input to the installed system voice search activity. */
final class TvSpeechSearch {
  static final int REQUEST_CODE = 181;

  private TvSpeechSearch() {}

  static Intent request() {
    return request(false);
  }

  static Intent request(boolean channel) {
    return new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        .putExtra(RecognizerIntent.EXTRA_PROMPT, channel ? "说出频道名称，例如中央十三台" : "按住遥控器话筒键，说出作品名称");
  }

  static String firstResult(Intent data) {
    List<String> matches = results(data == null ? null : data.getExtras());
    return matches.isEmpty() ? "" : matches.get(0);
  }

  static List<String> results(Bundle data) {
    List<String> clean = new ArrayList<>();
    ArrayList<String> matches = data == null ? null : data.getStringArrayList(RecognizerIntent.EXTRA_RESULTS);
    if (matches == null && data != null) matches = data.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
    if (matches != null) for (String match : matches)
      if (match != null && !match.trim().isEmpty() && !clean.contains(match.trim())) clean.add(match.trim());
    return clean;
  }
}
