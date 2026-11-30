package io.github.weizuo909.suixintheatre;

import static org.junit.Assert.*;

import org.junit.Test;

public class AutoPaginationTest {
  @Test
  public void repeatedLayoutAndIncrementalEventsDoNotStartDuplicateRequests() {
    AutoPagination paging = new AutoPagination();
    assertFalse(paging.claim(1, true, true, true, 12, true));
    assertFalse(paging.claim(1, false, true, true, 12, false));
    assertTrue(paging.claim(1, false, true, true, 12, true));
    assertFalse(paging.claim(1, false, true, true, 12, true));
    assertFalse(paging.claim(2, true, true, true, 12, true));
    assertTrue(paging.claim(2, false, true, true, 24, true));
  }

  @Test
  public void emptyMatchesContinueWithBoundedDemandAndResumeOnActualUserScroll() {
    AutoPagination paging = new AutoPagination();
    assertTrue(paging.claim(1, false, true, true, 0, true));
    for (int i = 0; i < AutoPagination.MAX_EMPTY_CONTINUATIONS; i++)
      assertTrue(paging.claim(i + 2, false, true, true, 0, true));
    long waiting = AutoPagination.MAX_EMPTY_CONTINUATIONS + 2;
    assertFalse(paging.claim(waiting, false, true, true, 0, true));
    assertFalse(paging.claim(waiting, false, true, true, 0, true));
    paging.userScrolled();
    assertTrue(paging.claim(waiting, false, true, true, 0, true));
    assertTrue(paging.claim(waiting + 1, false, true, true, 8, true));
  }

  @Test
  public void ErrorsWithoutCursorProgressAndExhaustedListsNeverLoop() {
    AutoPagination paging = new AutoPagination();
    for (int i = 0; i < 10; i++) {
      paging.userScrolled();
      assertFalse(paging.claim(i, false, true, false, 0, true));
      assertFalse(paging.claim(i, false, false, true, 20, true));
    }
  }
}
