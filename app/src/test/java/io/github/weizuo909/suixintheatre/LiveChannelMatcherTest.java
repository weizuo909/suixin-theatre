package io.github.weizuo909.suixintheatre;

import static org.junit.Assert.*;
import java.util.*;
import org.junit.Test;

public class LiveChannelMatcherTest {
  private final List<LiveCatalog.Channel> channels = Arrays.asList(
      new LiveCatalog.Channel("CCTV-1 综合", "央视"),
      new LiveCatalog.Channel("CCTV13", "央视"),
      new LiveCatalog.Channel("CCTV-5 体育", "央视"),
      new LiveCatalog.Channel("CCTV-5+ 体育赛事", "体育"),
      new LiveCatalog.Channel("河北卫视", "卫视"),
      new LiveCatalog.Channel("河南卫视", "卫视"));

  @Test public void spokenAliasesSelectOnlyTheExactStation() {
    for (String query : Arrays.asList("中央13", "中央十三台", "央视十三套", "CCTV13", "央视新闻", "中央十三台。", "请帮我切换到中央十三台"))
      assertEquals(query, "CCTV13", certain(query).name);
    assertEquals("河北卫视", certain("河北卫视").name);
    assertEquals("CCTV-1 综合", certain("中央一套").name);
    assertEquals("CCTV-5 体育", certain("中央五套").name);
    assertEquals("CCTV-5+ 体育赛事", certain("CCTV5+").name);
  }

  @Test public void absentNumberProvinceAndChannelTypeNeverAutoplayAnotherStation() {
    assertTrue(rank("中央十一台").isEmpty());
    assertNull(certain("河北新闻"));
    assertEquals("河北卫视", rank("河北新闻").get(0).channel.name);
    assertEquals(1, rank("河北").size());
    assertNull(certain("河背卫视"));
    assertEquals("河北卫视", rank("河背卫视").get(0).channel.name);
    assertNull(certain("新闻"));
    assertNull(certain(""));
  }

  @Test public void conflictingSpeechAlternativesStayAsCandidates() {
    assertNull(LiveChannelMatcher.certain(LiveChannelMatcher.rank(channels, Arrays.asList("中央一台", "中央十三台"))));
    assertEquals("CCTV13", LiveChannelMatcher.certain(LiveChannelMatcher.rank(channels,
        Arrays.asList("中央十三台", "CCTV13"))).name);
  }

  private List<LiveChannelMatcher.Match> rank(String query) {
    return LiveChannelMatcher.rank(channels, Collections.singletonList(query));
  }
  private LiveCatalog.Channel certain(String query) { return LiveChannelMatcher.certain(rank(query)); }
}
