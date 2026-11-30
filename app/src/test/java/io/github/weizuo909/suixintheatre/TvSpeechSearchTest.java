package io.github.weizuo909.suixintheatre;

import static org.junit.Assert.*;

import android.content.Intent;
import android.speech.RecognizerIntent;
import java.util.ArrayList;
import java.util.Arrays;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class TvSpeechSearchTest {
  @Test
  public void requestsChineseFreeFormRecognitionFromTvSystem() {
    Intent request = TvSpeechSearch.request();
    assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, request.getAction());
    assertEquals(
        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
        request.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL));
    assertEquals("zh-CN", request.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE));
    assertEquals(3, request.getIntExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 0));
  }

  @Test
  public void ignoresEmptyCandidatesAndHandlesMissingResults() {
    assertEquals("", TvSpeechSearch.firstResult(null));
    assertEquals("", TvSpeechSearch.firstResult(new Intent()));
    Intent result = new Intent();
    result.putStringArrayListExtra(
        RecognizerIntent.EXTRA_RESULTS,
        new ArrayList<>(Arrays.asList(" ", " 爱·回家之三代同糖 ", "备用候选")));
    assertEquals("爱·回家之三代同糖", TvSpeechSearch.firstResult(result));
  }
}
