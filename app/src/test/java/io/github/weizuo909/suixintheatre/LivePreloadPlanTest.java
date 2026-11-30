package io.github.weizuo909.suixintheatre;

import static org.junit.Assert.*;
import java.util.*;
import org.junit.Test;

public class LivePreloadPlanTest {
  @Test public void noBackgroundStreamsAreLoadedUntilTheViewerFocusesAChannel() {
    List<LiveCatalog.Channel> all = new ArrayList<>();
    for (int i = 0; i < 100; i++) all.add(channel("台" + i));
    assertTrue(LivePreloadPlan.choose(all, all.get(50), null).isEmpty());
    List<LiveCatalog.Channel> chosen = LivePreloadPlan.choose(all, all.get(50), all.get(51));
    assertEquals(1, chosen.size());
    assertSame(all.get(51), chosen.get(0));
  }

  @Test public void onlyFocusedVisibleChannelIsWarmed() {
    LiveCatalog.Channel first = channel("台一"), second = channel("台二"), third = channel("台三");
    List<LiveCatalog.Channel> all = Arrays.asList(first, second, third);
    assertEquals(Collections.singletonList(third), LivePreloadPlan.choose(all, first, third));
    assertTrue(LivePreloadPlan.choose(all, first, channel("旧组频道")).isEmpty());
    assertTrue(LivePreloadPlan.choose(Collections.emptyList(), first, third).isEmpty());
  }

  @Test public void SameStationAndMissingRoutesNeverConsumeExtraSlots() {
    LiveCatalog.Channel cctv = channel("CCTV1"), alias = channel("CCTV-1 综合"), other = channel("其他");
    LiveCatalog.Channel missing = new LiveCatalog.Channel("空台", "央视");
    assertTrue(LivePreloadPlan.choose(Arrays.asList(cctv, alias, missing, other), cctv, alias).isEmpty());
    assertTrue(LivePreloadPlan.choose(Arrays.asList(cctv, alias, missing, other), cctv, missing).isEmpty());
    assertEquals(Collections.singletonList(other),
        LivePreloadPlan.choose(Arrays.asList(cctv, alias, missing, other), cctv, other));
  }

  private static LiveCatalog.Channel channel(String name) {
    LiveCatalog.Channel channel = new LiveCatalog.Channel(name, "央视");
    channel.urls.add("https://example.test/" + name + ".m3u8");
    return channel;
  }
}
