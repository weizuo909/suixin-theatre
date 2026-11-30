package io.github.weizuo909.suixintheatre;

/** Compatible entry point for existing shortcuts, routed to the shared playback session. */
public final class LiveActivity extends android.app.Activity {
  @Override
  public void onCreate(android.os.Bundle state) {
    super.onCreate(state);
    startActivity(
        new android.content.Intent(this, MainActivity.class)
            .putExtra("open_live", true)
            .addFlags(
                android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP
                    | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP));
    finish();
  }
}
