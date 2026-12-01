package io.github.weizuo909.suixintheatre;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import io.github.weizuo909.suixintheatre.CatalogModels.Kind;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29)
public class PhoneBrowseLayoutTest {
  @Test
  public void rotatedPhoneKeepsFullWidthCatalogueForEveryContentType() {
    for (Kind kind : new Kind[] {Kind.SHORT, Kind.SERIES, Kind.MOVIE}) {
      assertFalse(HubFragment.sidePreview(false, kind, 890, 400));
      assertFalse(HubFragment.sidePreview(false, kind, 400, 400));
    }
  }

  @Test
  public void largeTabletAndTelevisionCanKeepTheirSidePreview() {
    assertTrue(HubFragment.sidePreview(false, Kind.SHORT, 900, 700));
    assertTrue(HubFragment.sidePreview(true, Kind.SERIES, 960, 540));
    assertTrue(HubFragment.sidePreview(true, Kind.MOVIE, 960, 540));
    assertFalse(HubFragment.sidePreview(true, Kind.SHORT, 960, 540));
  }

  @Test
  public void landscapePhoneUsesCompactDetailWhilePortraitAndTvKeepTheirLayouts() {
    assertTrue(DetailFragment.landscapePhone(false, 2670, 1200));
    assertFalse(DetailFragment.landscapePhone(false, 1200, 2670));
    assertFalse(DetailFragment.landscapePhone(true, 1920, 1080));
  }
}
