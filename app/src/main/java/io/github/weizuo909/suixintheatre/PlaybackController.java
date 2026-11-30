package io.github.weizuo909.suixintheatre;

import static io.github.weizuo909.suixintheatre.CatalogModels.*;

import android.app.ActivityManager;
import android.content.*;
import android.os.*;
import androidx.media3.common.*;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.hls.HlsManifest;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.preload.*;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import java.util.*;

@UnstableApi
final class PlaybackController {
  enum State {
    IDLE,
    RESOLVING,
    PREPARING,
    BUFFERING,
    PLAYING,
    PAUSED,
    ENDED,
    ERROR
  }

  interface Listener {
    void changed();

    void playerChanged(ExoPlayer player);
  }

  final Context context;
  final CatalogRepository repo;
  final VideoCacheStore cache;
  final SharedPreferences settings;
  final Handler main = new Handler(Looper.getMainLooper());
  final PlaybackPolicy.Session session = new PlaybackPolicy.Session();
  ExoPlayer player;
  DefaultPreloadManager preload;
  MediaSources sources;
  SafeLiveSpeedControl liveSpeed;
  PreloadAwareLoadControl preloadLoad;
  final List<DefaultTrackSelector> trackSelectors = new ArrayList<>();
  TrackSelectionParameters appliedTrackPreferences;
  String selectedMediaIdentity = "";
  MediaItem currentItem, nextItem;
  CatalogRepository.Resolved nextResolved;
  Content content;
  LiveCatalog.Channel channel;
  int episode, route, playingRank;
  State state = State.IDLE;
  String message = "", preloadMessage = "";
  boolean live, foreground = true, speech;
  RequestScope resolveJob, preloadJob;
  Listener listener;
  long token, startAt, firstFrameMs = -1, bufferSince, rebufferMs;
  int stalls;
  boolean rendered, completed, preloadComplete;
  boolean profileLive, profileShort, livePositionSet, refreshTried, preloadPaused;
  long installedToken, resumePosition, playedMs, maxBuffered, tickedAt, liveStableSince;
  long liveRefillLastProgressAt, liveRefillHighestMs, liveRefillInitialMs;
  boolean metricRecorded, usedPreload, localCacheHit;
  final PlaybackMetrics metrics;
  String metricKind = "";

  void finishMetrics() {
    if (metricRecorded) return;
    metricRecorded = true;
    long stalled = rebufferMs + (bufferSince > 0 ? SystemClock.elapsedRealtime() - bufferSince : 0);
    metrics.record(
        metricKind,
        currentItem == null ? "" : currentItem.mediaId,
        firstFrameMs,
        playedMs,
        stalled,
        stalls,
        maxBuffered,
        currentItem == null || sources == null ? 0 : sources.cachedBytes(currentItem.mediaId),
        usedPreload,
        localCacheHit,
        state == State.ERROR);
  }

  void resetMetrics(String kind) {
    finishMetrics();
    metricKind = kind;
    metricRecorded = false;
    playedMs = maxBuffered = 0;
    tickedAt = 0;
    usedPreload = localCacheHit = false;
  }

  long failureAt, recoveryReadySince;
  int routeAttempts, windowRecoveries;
  final Set<Integer> failedLiveRoutes = new HashSet<>();
  final LiveRouteHealth liveRouteHealth = new LiveRouteHealth();
  final LiveSessionStats liveStats = new LiveSessionStats();
  long preloadDuration;
  String attemptedNext = "";
  boolean recovering;
  LiveRouteProbe routeProbe;
  LiveRouteProbe.Batch routeProbeBatch;
  final List<LiveCatalog.Channel> liveBrowseCandidates = new ArrayList<>();
  LiveCatalog.Channel focusedLiveChannel;
  final Map<String, LiveWarm> liveWarm = new LinkedHashMap<>();
  final Map<String, Integer> liveWarmRoutes = new HashMap<>();
  final Map<String, Long> liveWarmRetryAt = new HashMap<>();
  final Set<Integer> liveWarmRanks = new HashSet<>();
  int liveWarmRank;

  static final class LiveWarm {
    final LiveCatalog.Channel channel;
    final MediaItem item;
    final int rank, route;
    final long at;
    boolean complete;
    long completedAtDenialGeneration = -1;
    LiveWarm(LiveCatalog.Channel channel, MediaItem item, int rank, int route, long at) {
      this.channel = channel; this.item = item; this.rank = rank; this.route = route; this.at = at;
    }
  }
  Runnable recoveryDeadline;
  Runnable liveScanJob;

  void clearRecovery() {
    recovering = false;
    recoveryReadySince = 0;
    if (liveScanJob != null) {
      main.removeCallbacks(liveScanJob);
      liveScanJob = null;
    }
    cancelRouteProbe();
    if (recoveryDeadline != null) {
      main.removeCallbacks(recoveryDeadline);
      recoveryDeadline = null;
    }
  }

  void startRecovery() {
    if (recovering) return;
    recovering = true;
    failedLiveRoutes.clear();
    failureAt = SystemClock.elapsedRealtime();
    routeAttempts = 0;
    windowRecoveries = 0;
    refreshTried = false;
    recoveryDeadline =
        () -> {
          if (!recovering) return;
          if (player != null && player.isPlaying()) {
            clearRecovery();
            return;
          }
          if (resolveJob != null) resolveJob.cancel();
          token = session.begin();
          installedToken = 0;
          cancelPreload();
          if (player != null) player.stop();
          state = State.ERROR;
          message = "线路恢复超时，请重试或手动选择线路";
          clearRecovery();
          notifyChange();
        };
    main.postDelayed(recoveryDeadline, 30000);
  }

  final Runnable ticker =
      new Runnable() {
        int ticks;

        public void run() {
          if (player != null) {
            long now = SystemClock.elapsedRealtime();
            boolean playing = player.isPlaying();
            if (tickedAt > 0 && playing) playedMs += Math.min(1000, now - tickedAt);
            if (!live || !playing) liveStableSince = 0;
            else if (liveStableSince == 0) liveStableSince = now;
            tickedAt = now;
            maxBuffered = Math.max(maxBuffered, buffered());
            if (live) liveStats.sampleBuffer(buffered());
            if (recovering) {
              if (player.isPlaying()) {
                if (recoveryReadySince == 0) recoveryReadySince = now;
                else if (now - recoveryReadySince >= 2500) clearRecovery();
              } else recoveryReadySince = 0;
            }
            if (++ticks % 10 == 0) {
              save();
              if (live && channel != null && playing)
                liveRouteHealth.played(channel.urls.get(route), now - liveStableSince);
            }
            if (live && channel != null && liveScanJob == null
                && (state == State.PREPARING || state == State.BUFFERING)
                && foreground && !speech) {
              if (rendered && bufferSince > 0) {
                long currentBuffer = buffered();
                if (currentBuffer >= liveRefillHighestMs + 500) {
                  liveRefillHighestMs = currentBuffer;
                  liveRefillLastProgressAt = now;
                }
                long noProgress = now - liveRefillLastProgressAt;
                if (channel.urls.size() == 1 && !player.isLoading()
                    && PlaybackPolicy.liveRefillCanRelax(noProgress,
                        currentBuffer, preloadLoad.liveRebufferTargetMs())) {
                  preloadLoad.setLiveRebufferTargetMs(currentBuffer);
                  liveStats.refillTarget(currentBuffer);
                }
                if (PlaybackPolicy.liveRefillNeedsRecovery(now - bufferSince, noProgress)
                    || PlaybackPolicy.liveRefillTooSlow(now - bufferSince,
                        Math.max(0, liveRefillHighestMs - liveRefillInitialMs),
                        channel.urls.size()))
                  failedLive("STALL_TIMEOUT");
              } else if (PlaybackPolicy.liveNeedsRecovery(true, false, false,
                  now - startAt, 0)) failedLive("STALL_TIMEOUT");
            }
            if (foreground && !speech) coordinatePreload();
            notifyChange();
          }
          main.postDelayed(this, 500);
        }
      };

  PlaybackController(Context context, CatalogRepository repo) {
    this.context = context.getApplicationContext();
    this.repo = repo;
    cache = VideoCacheStore.get(context);
    metrics = new PlaybackMetrics(context);
    settings = context.getSharedPreferences("preferences", 0);
    main.post(ticker);
  }

  void setListener(Listener l) {
    listener = l;
    if (l != null && player != null) l.playerChanged(player);
  }

  void notifyChange() {
    if (listener != null) listener.changed();
  }

  void engine(boolean isLive, boolean shortForm) {
    if (player != null && profileLive == isLive && profileShort == shortForm) return;
    cancelPreload();
    cancelRouteProbe();
    if (player != null) {
      player.release();
      preload.release();
    }
    playingRank = liveWarmRank = 0;
    currentItem = nextItem = null;
    nextResolved = null;
    trackSelectors.clear();
    appliedTrackPreferences = null;
    selectedMediaIdentity = "";
    profileLive = isLive;
    profileShort = shortForm;
    ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
    PlaybackPolicy.Profile p =
        new PlaybackPolicy.Profile(
            isLive, shortForm, am.isLowRamDevice(), Runtime.getRuntime().maxMemory());
    DefaultLoadControl load =
        new DefaultLoadControl.Builder()
            .setBufferDurationsMs(p.min, p.max, p.start, p.restart)
            .setTargetBufferBytes(p.memory)
            .setPlayerTargetBufferBytes("preload", p.preloadMemory)
            .setPrioritizeTimeOverSizeThresholds(false)
            .setBackBuffer(isLive ? 0 : 5000, true)
            .build();
    sources = new MediaSources(context, cache);
    DefaultPreloadManager.Builder builder =
        new DefaultPreloadManager.Builder(
            context,
            (Integer rank) ->
                (rank == playingRank || (live ? liveWarmRanks.contains(rank) : rank == playingRank + 1)) && foreground && !speech
                    ? DefaultPreloadManager.PreloadStatus.specifiedRangeLoaded(
                        live ? LivePreloadPlan.MEDIA_TARGET_MS : preloadDuration)
                    : DefaultPreloadManager.PreloadStatus.PRELOAD_STATUS_NOT_PRELOADED);
    preloadLoad = new PreloadAwareLoadControl(load);
    TrackSelectionParameters initialTracks = trackPreferences();
    builder
        .setLoadControl(preloadLoad)
        .setMediaSourceFactory(sources)
        .setTrackSelectorFactory(
            selectorContext -> {
              DefaultTrackSelector selector =
                  new DefaultTrackSelector(selectorContext, initialTracks);
              trackSelectors.add(selector);
              return selector;
            });
    preload = builder.build();
    preload.setCurrentPlayingIndex(0);
    preload.addListener(
        new PreloadManagerListener() {
          @Override
          public void onCompleted(MediaItem item) {
            if (live) {
              for (LiveWarm warm : liveWarm.values()) if (warm.item.equals(item)) {
                warm.complete = true;
                warm.completedAtDenialGeneration = preloadLoad.preloadDenialGeneration();
              }
              updateLivePreloadMessage();
              return;
            }
            if (nextItem != null && nextItem.equals(item)) {
              preloadComplete = true;
              preloadMessage = "下一项已缓冲";
              notifyChange();
            }
          }

          @Override
          public void onError(PreloadException error) {
            if (live) {
              for (LiveWarm warm : new ArrayList<>(liveWarm.values())) if (warm.item.equals(error.mediaItem)) {
                String key = LivePreloadPlan.key(warm.channel);
                discardLiveWarm(key);
                int next = warm.route + 1;
                liveWarmRoutes.put(key, next < Math.min(3, warm.channel.urls.size()) ? next : 0);
                if (next >= Math.min(3, warm.channel.urls.size()))
                  liveWarmRetryAt.put(key, SystemClock.elapsedRealtime() + 15000);
                break;
              }
              updateLivePreloadMessage();
              return;
            }
            preloadMessage = "下一项稍后重试";
            notifyChange();
          }
        });
    liveSpeed = new SafeLiveSpeedControl();
    player =
        builder.buildExoPlayer(
            new ExoPlayer.Builder(context).setLivePlaybackSpeedControl(liveSpeed));
    player.setAudioAttributes(
        new AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build(),
        true);
    player.setHandleAudioBecomingNoisy(true);
    final ExoPlayer observed = player;
    player.addListener(
        new Player.Listener() {
          boolean current() {
            return observed == player
                && installedToken == token
                && currentItem != null
                && currentItem.equals(observed.getCurrentMediaItem());
          }

          @Override
          public void onPlaybackStateChanged(int value) {
            if (!current()) return;
            if (value == Player.STATE_BUFFERING) {
              if (live) liveStableSince = 0;
              state = rendered ? State.BUFFERING : State.PREPARING;
              if (rendered && player.getPlayWhenReady() && bufferSince == 0) {
                bufferSince = SystemClock.elapsedRealtime();
                liveRefillLastProgressAt = bufferSince;
                liveRefillHighestMs = buffered();
                liveRefillInitialMs = liveRefillHighestMs;
                stalls++;
                if (live) liveStats.buffering(bufferSince);
              }
              if (live && rendered) message = "正在缓冲，为保证播放质量";
            } else if (value == Player.STATE_READY) {
              if (bufferSince > 0) {
                rebufferMs += SystemClock.elapsedRealtime() - bufferSince;
                bufferSince = 0;
              }
              if (live) liveStats.ready(SystemClock.elapsedRealtime());
              liveRefillLastProgressAt = liveRefillHighestMs = liveRefillInitialMs = 0;
              state = player.getPlayWhenReady() ? State.PLAYING : State.PAUSED;
              message = "";
            } else if (value == Player.STATE_ENDED) {
              state = State.ENDED;
              save();
              if (!live
                  && session.end(token)
                  && settings.getBoolean("auto_next", true)
                  && content != null
                  && episode + 1 < content.episodes.size()) {
                Content nextContent = content;
                int nextIndex = episode + 1;
                long endedToken = token;
                main.post(
                    () -> {
                      if (session.current(endedToken) && state == State.ENDED)
                        play(nextContent, nextIndex, 0);
                    });
                return;
              }
            }
            notifyChange();
          }

          @Override
          public void onIsPlayingChanged(boolean playing) {
            if (!current()) return;
            if (live && !playing) liveStableSince = 0;
            if (live && !playing && !player.getPlayWhenReady())
              liveStats.ready(SystemClock.elapsedRealtime());
            if (player.getPlaybackState() == Player.STATE_READY)
              state = playing ? State.PLAYING : State.PAUSED;
            notifyChange();
          }

          @Override
          public void onRenderedFirstFrame() {
            if (!current()) return;
            if (!rendered) {
              rendered = true;
              firstFrameMs = SystemClock.elapsedRealtime() - startAt;
              if (live) liveStats.firstFrame(SystemClock.elapsedRealtime());
            }
            notifyChange();
          }

          @Override
          public void onVideoSizeChanged(VideoSize size) {
            if (current()) {
              if (live) liveStats.videoSize(size.width, size.height);
              notifyChange();
            }
          }

          @Override
          public void onPlayerError(PlaybackException error) {
            if (!current()) return;
            if (live && error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
              startRecovery();
              if (windowRecoveries++ < 1 && SystemClock.elapsedRealtime() - failureAt < 30000) {
                livePositionSet = false;
                player.seekToDefaultPosition();
                player.prepare();
                return;
              }
            }
            failed(error.getErrorCodeName());
          }

          @Override
          public void onTimelineChanged(Timeline timeline, int reason) {
            if (!current()) return;
            if (live && !timeline.isEmpty()) {
              Timeline.Window window = timeline.getWindow(0, new Timeline.Window());
              long duration = window.getDurationMs();
              Object manifest = player.getCurrentManifest();
              if (window.isLive() && manifest instanceof HlsManifest && duration > 0) {
                HlsManifest h = (HlsManifest) manifest;
                long segment = h.mediaPlaylist.targetDurationUs / 1000;
                long hold =
                    h.mediaPlaylist.serverControl.holdBackUs == C.TIME_UNSET
                        ? 0
                        : h.mediaPlaylist.serverControl.holdBackUs / 1000;
                long offset = PlaybackPolicy.liveOffset(segment, hold, duration);
                if (bufferSince == 0) {
                  long target = PlaybackPolicy.liveRefillTarget(duration, segment);
                  preloadLoad.setLiveRebufferTargetMs(target);
                  liveStats.refillTarget(target);
                }
                if (!livePositionSet) {
                  liveSpeed.targetMs(offset);
                  livePositionSet = true;
                  player.seekTo(Math.max(0, duration - offset));
                }
              }
            }
          }
        });
    applySettings();
    if (listener != null) listener.playerChanged(player);
  }

  TrackSelectionParameters trackPreferences() {
    TrackSelectionParameters.Builder preferences =
        new TrackSelectionParameters.Builder(context)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !settings.getBoolean("subtitles", false))
            .setMaxVideoSize(Integer.MAX_VALUE, Integer.MAX_VALUE);
    String quality = settings.getString("quality", "自动");
    if (quality.equals("720p")) preferences.setMaxVideoSize(1280, 720);
    else if (quality.equals("1080p")) preferences.setMaxVideoSize(1920, 1080);
    return preferences.build();
  }

  void applySettings() {
    if (player == null) return;
    TrackSelectionParameters preferences = trackPreferences();
    boolean changed =
        appliedTrackPreferences != null && !appliedTrackPreferences.equals(preferences);
    MediaSources.Entry previousNext =
        changed && nextItem != null ? sources.entries.get(nextItem.mediaId) : null;
    CatalogRepository.Resolved previousResolution = changed ? nextResolved : null;
    String previousAttempt = attemptedNext;
    if (changed) cancelPreload();
    appliedTrackPreferences = preferences;
    for (DefaultTrackSelector selector : trackSelectors) {
      if (selector != player.getTrackSelector()) selector.setParameters(preferences);
    }
    // Preserve only this programme's manual selection while changing global preferences.
    player.setTrackSelectionParameters(
        player
            .getTrackSelectionParameters()
            .buildUpon()
            .setMaxVideoSize(preferences.maxVideoWidth, preferences.maxVideoHeight)
            .setTrackTypeDisabled(
                C.TRACK_TYPE_TEXT, preferences.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT))
            .build());
    if (!live) player.setPlaybackSpeed(settings.getFloat("speed", 1f));
    if (changed && previousNext != null && foreground && !speech) {
      // New source/period is selected with the new parameters. Never reuse old selected tracks.
      nextResolved = previousResolution;
      nextItem = sources.register(previousNext);
      attemptedNext = previousAttempt;
      if (!previousNext.live) cache.protectNext(nextItem.mediaId + "|");
      if (previousNext.live) livePreloadAt = SystemClock.elapsedRealtime();
      preload.add(nextItem, playingRank + 1);
      preloadPaused = !mayPreload();
      preloadLoad.setPreloadAllowed(!preloadPaused);
      preloadMessage = "设置已更新，正在重新预缓冲";
      preload.invalidate();
    } else if (changed) coordinatePreload();
    notifyChange();
  }

  void selectMediaTracks(String identity) {
    if (identity.equals(selectedMediaIdentity)) return;
    selectedMediaIdentity = identity;
    // TrackGroup overrides belong to one episode/route, never to another programme.
    player.setTrackSelectionParameters(trackPreferences());
  }

  long position() {
    return player == null ? 0 : Math.max(0, player.getCurrentPosition());
  }

  long duration() {
    return player == null || player.getDuration() == C.TIME_UNSET ? 0 : player.getDuration();
  }

  long buffered() {
    return player == null ? 0 : Math.max(0, player.getTotalBufferedDuration());
  }

  long bufferedPosition() {
    return player == null ? 0 : Math.max(0, player.getBufferedPosition());
  }

  boolean mayPreload() {
    return player != null
        && PlaybackPolicy.mayPreload(
            foreground, speech, player.isPlaying(), player.isLoading(), buffered(), live);
  }

  void play(Content c, int index, long position) {
    if (index < 0 || index >= c.episodes.size()) {
      message = "暂无可播放剧集";
      state = State.ERROR;
      notifyChange();
      return;
    }
    save();
    finishMetrics();
    clearRecovery();
    channel = null;
    live = false;
    content = c;
    episode = index;
    route = 0;
    failureAt = SystemClock.elapsedRealtime();
    routeAttempts = 0;
    refreshTried = false;
    engine(false, c.key.kind == Kind.SHORT);
    begin(position);
  }

  private void begin(long position) {
    if (resolveJob != null) resolveJob.cancel();
    resetMetrics(content.key.kind.name());
    token = session.begin();
    installedToken = 0;
    final long expected = token;
    resumePosition = position;
    player.stop();
    startAt = SystemClock.elapsedRealtime();
    firstFrameMs = -1;
    rendered = false;
    livePositionSet = false;
    bufferSince = 0;
    stalls = 0;
    rebufferMs = 0;
    liveStableSince = 0;
    state = State.RESOLVING;
    message = content.key.source.equals("hongguo") ? "正在准备本地视频" : "正在解析播放地址";
    notifyChange();
    String wanted = content.episodes.get(episode).id;
    if (nextResolved != null
        && nextResolved.episode.id.equals(wanted)
        && route == 0
        && nextItem != null) {
      CatalogRepository.Resolved ready = nextResolved;
      MediaItem prepared = nextItem;
      nextItem = null;
      nextResolved = null;
      preloadComplete = false;
      install(ready, prepared, position);
      return;
    }
    cancelPreload();
    player.pause();
    resolveJob =
        repo.resolve(
            content,
            episode,
            route,
            refreshTried,
            new CatalogRepository.Callback<>() {
              public void result(CatalogRepository.Resolved result) {
                if (!session.current(expected)) return;
                install(result, null, position);
              }

              public void error(String error) {
                if (session.current(expected)) failed(error);
              }
            });
  }

  void install(CatalogRepository.Resolved r, MediaItem prepared, long position) {
    usedPreload = prepared != null;
    localCacheHit = r.cached;
    MediaItem item =
        prepared != null
            ? prepared
            : sources.register(new MediaSources.Entry(r.identity(), r.url, r.headers, false));
    playingRank++;
    if (prepared == null) {
      preload.remove(item);
      preload.add(item, playingRank);
    }
    preload.setCurrentPlayingIndex(playingRank);
    MediaSource media = preload.getMediaSource(item);
    content = r.content;
    for (int i = 0; i < content.episodes.size(); i++)
      if (content.episodes.get(i).id.equals(r.episode.id)) {
        episode = i;
        break;
      }
    for (int i = 0; i < r.episode.routes.size(); i++)
      if (r.episode.routes.get(i).id.equals(r.route.id)) {
        route = i;
        break;
      }
    MediaItem old = currentItem;
    currentItem = item;
    installedToken = token;
    cache.protectCurrent(item.mediaId + "|");
    cache.protectNext("");
    selectMediaTracks(item.mediaId);
    player.setRepeatMode(Player.REPEAT_MODE_OFF);
    player.setMediaSource(media, Math.max(0, position));
    player.prepare();
    player.setPlayWhenReady(foreground && !speech);
    if (old != null && !old.equals(item)) {
      preload.remove(old);
      if (!old.mediaId.equals(item.mediaId)) sources.forget(old.mediaId);
    }
    state = State.PREPARING;
    message = "正在缓冲";
    attemptedNext = "";
    applySettings();
    notifyChange();
  }

  void playLive(LiveCatalog.Channel selected, int selectedRoute) {
    if (selected == null || selected.urls.isEmpty()) {
      state = State.ERROR;
      message = "该频道没有可用线路";
      notifyChange();
      return;
    }
    cancelRouteProbe();
    save();
    finishMetrics();
    clearRecovery();
    content = null;
    channel = selected;
    live = true;
    liveStats.start(SystemClock.elapsedRealtime());
    route = Math.max(0, Math.min(selectedRoute, selected.urls.size() - 1));
    if (selectedRoute == 0)
      route = liveRouteHealth.best(selected.urls, Collections.emptySet(), SystemClock.elapsedRealtime());
    LiveWarm warm = liveWarm.get(LivePreloadPlan.key(selected));
    if (selectedRoute == 0 && warm != null
        && warm.route == route && SystemClock.elapsedRealtime() - warm.at < LivePreloadPlan.FRESH_MS)
      route = warm.route;
    failureAt = SystemClock.elapsedRealtime();
    routeAttempts = 0;
    refreshTried = false;
    engine(true, false);
    startLive(false);
    focusedLiveChannel = null;
    settings.edit().putString("last_channel", selected.group + "/" + LiveCatalog.stationKey(selected.name)).apply();
  }

  void startLive(boolean retry) {
    if (resolveJob != null) resolveJob.cancel();
    resetMetrics("LIVE");
    liveStableSince = 0;
    preloadLoad.setPreloadAllowed(false);
    preloadLoad.setLiveRebufferTargetMs(PlaybackPolicy.LIVE_REFILL_TARGET_MS);
    liveStats.refillTarget(PlaybackPolicy.LIVE_REFILL_TARGET_MS);
    preloadPaused = true;
    token = session.begin();
    installedToken = 0;
    player.stop();
    startAt = SystemClock.elapsedRealtime();
    firstFrameMs = -1;
    rendered = false;
    livePositionSet = false;
    bufferSince = 0;
    liveRefillLastProgressAt = liveRefillHighestMs = liveRefillInitialMs = 0;
    stalls = 0;
    rebufferMs = 0;
    if (focusJob != null) {
      main.removeCallbacks(focusJob);
      focusJob = null;
    }
    state = State.PREPARING;
    message = retry ? "正在连接同台备用线路" : "正在连接频道";
    String identity =
        "live:" + channel.group + ":" + LiveCatalog.stationKey(channel.name) + ":" + route;
    String station = LivePreloadPlan.key(channel);
    LiveWarm warmed = liveWarm.remove(station);
    MediaItem item;
    if (warmed != null && warmed.item.mediaId.equals(identity)
        && warmed.channel.urls.get(warmed.route).equals(channel.urls.get(route))
        && SystemClock.elapsedRealtime() - warmed.at < LivePreloadPlan.FRESH_MS) {
      item = warmed.item;
      playingRank = warmed.rank;
      liveWarmRanks.remove(warmed.rank);
      usedPreload = warmHasReusableSamples(warmed);
    } else {
      if (warmed != null) {
        liveWarmRanks.remove(warmed.rank);
        preload.remove(warmed.item);
        sources.forget(warmed.item.mediaId);
      }
      playingRank = ++liveWarmRank;
      Map<String, String> headers = new HashMap<>();
      headers.put("User-Agent", NetworkClients.USER_AGENT);
      item = sources.register(new MediaSources.Entry(identity, channel.urls.get(route), headers, true));
      preload.remove(item);
      preload.add(item, playingRank);
    }
    preload.setCurrentPlayingIndex(playingRank);
    MediaItem old = currentItem;
    currentItem = item;
    installedToken = token;
    cache.protectCurrent(item.mediaId + "|");
    selectMediaTracks(item.mediaId);
    player.setRepeatMode(channel.urls.get(route).startsWith("asset:///")
        ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
    player.setMediaSource(preload.getMediaSource(item));
    player.prepare();
    player.setPlayWhenReady(foreground && !speech);
    if (old != null && !old.equals(item)) {
      preload.remove(old);
      if (!old.mediaId.equals(item.mediaId)) sources.forget(old.mediaId);
    }
    notifyChange();
  }

  long livePreloadAt;
  Runnable focusJob;

  void focusChannel(LiveCatalog.Channel target) {
    if (focusJob != null) main.removeCallbacks(focusJob);
    if (!live || LivePreloadPlan.key(target).equals(LivePreloadPlan.key(channel))) {
      focusedLiveChannel = null;
      return;
    }
    focusJob = () -> {
      focusedLiveChannel = target;
      coordinatePreload();
    };
    main.postDelayed(focusJob, 500);
  }

  void setLiveBrowseCandidates(List<LiveCatalog.Channel> candidates) {
    liveBrowseCandidates.clear();
    liveBrowseCandidates.addAll(candidates);
    focusedLiveChannel = null;
    if (candidates.isEmpty()) {
      clearLiveWarm();
      if (focusJob != null) main.removeCallbacks(focusJob);
      focusJob = null;
    } else if (live) coordinatePreload();
  }

  private void cancelRouteProbe() {
    if (routeProbeBatch != null) routeProbeBatch.cancel();
    routeProbeBatch = null;
  }

  private void discardLiveWarm(String key) {
    LiveWarm warm = liveWarm.remove(key);
    if (warm == null) return;
    liveWarmRanks.remove(warm.rank);
    if (preload != null) preload.remove(warm.item);
    if (sources != null && (currentItem == null || !warm.item.mediaId.equals(currentItem.mediaId)))
      sources.forget(warm.item.mediaId);
  }

  private void clearLiveWarm() {
    for (String key : new ArrayList<>(liveWarm.keySet())) discardLiveWarm(key);
    liveWarmRanks.clear();
    liveWarmRoutes.clear();
    liveWarmRetryAt.clear();
  }

  boolean warmHasReusableSamples(LiveWarm warm) {
    return warm.complete && preloadLoad != null
        && warm.completedAtDenialGeneration == preloadLoad.preloadDenialGeneration();
  }

  private void updateLivePreloadMessage() {
    int ready = 0;
    for (LiveWarm warm : liveWarm.values()) if (warmHasReusableSamples(warm)) ready++;
    String message = ready > 0 ? "已预热 " + ready + " 个频道"
        : liveWarm.isEmpty() ? "" : "正在预热邻近频道";
    if (!message.equals(preloadMessage)) {
      preloadMessage = message;
      notifyChange();
    }
  }

  private void coordinateLivePreload() {
    List<LiveCatalog.Channel> desired = LivePreloadPlan.choose(liveBrowseCandidates, channel, focusedLiveChannel);
    Set<String> keys = new HashSet<>();
    for (LiveCatalog.Channel candidate : desired) keys.add(LivePreloadPlan.key(candidate));
    long now = SystemClock.elapsedRealtime();
    boolean changed = false;
    for (LiveWarm warm : new ArrayList<>(liveWarm.values())) {
      String key = LivePreloadPlan.key(warm.channel);
      if (!keys.contains(key) || now - warm.at >= LivePreloadPlan.FRESH_MS) {
        discardLiveWarm(key);
        if (key.equals(LivePreloadPlan.key(focusedLiveChannel))) focusedLiveChannel = null;
        changed = true;
      }
    }
    for (LiveCatalog.Channel candidate : desired) {
      String key = LivePreloadPlan.key(candidate);
      if (!key.equals(LivePreloadPlan.key(focusedLiveChannel))) continue;
      if (liveWarm.containsKey(key) || now < liveWarmRetryAt.getOrDefault(key, 0L)) continue;
      int selectedRoute = liveWarmRoutes.getOrDefault(key,
          liveRouteHealth.best(candidate.urls, Collections.emptySet(), now));
      selectedRoute = Math.max(0, Math.min(selectedRoute, candidate.urls.size() - 1));
      String identity = "live:" + candidate.group + ":" + LiveCatalog.stationKey(candidate.name) + ":" + selectedRoute;
      Map<String, String> headers = new HashMap<>();
      headers.put("User-Agent", NetworkClients.USER_AGENT);
      MediaItem item = sources.register(new MediaSources.Entry(identity, candidate.urls.get(selectedRoute), headers, true));
      int rank = ++liveWarmRank;
      liveWarm.put(key, new LiveWarm(candidate, item, rank, selectedRoute, now));
      liveWarmRanks.add(rank);
      preload.add(item, rank);
      changed = true;
    }
    if (changed) preload.invalidate();
    updateLivePreloadMessage();
  }

  private void failed(String reason) {
    if (live) {
      failedLive(reason);
      return;
    }
    long position = rendered ? position() : resumePosition;
    if (settings.getBoolean("failover", true)) startRecovery();
    if (settings.getBoolean("failover", true)
        && SystemClock.elapsedRealtime() - failureAt < 30000) {
      if (!refreshTried) {
        refreshTried = true;
        begin(position);
        return;
      }
      int count = content == null ? 0 : content.episodes.get(episode).routes.size();
      int candidate = route + 1;
      if (content != null) {
        List<Route> lines = content.episodes.get(episode).routes;
        while (candidate < count && !lines.get(route).compatibleWith(lines.get(candidate)))
          candidate++;
      }
      if (++routeAttempts < 3 && candidate < count) {
        route = candidate;
        begin(position);
        return;
      }
    }
    state = State.ERROR;
    message = "播放暂不可用：" + reason;
    clearRecovery();
    cancelPreload();
    notifyChange();
  }

  private void failedLive(String reason) {
    long now = SystemClock.elapsedRealtime();
    liveStats.failed(reason, now);
    android.util.Log.w("HongguoTV", "LIVE_ROUTE_FAIL " + LivePreloadPlan.key(channel)
        + " route=" + route + " code=" + reason);
    state = State.ERROR;
    if (settings.getBoolean("failover", true) && channel != null) {
      startRecovery();
      cancelPreload();
      focusedLiveChannel = null;
      liveRouteHealth.failed(channel.urls.get(route), now);
      failedLiveRoutes.add(route);
      if (now - failureAt < 30000) {
        int candidate = liveRouteHealth.best(channel.urls, failedLiveRoutes, now);
        if (candidate >= 0) {
          if (route != candidate) liveStats.switched();
          route = candidate;
          startLive(true);
          return;
        }
        scheduleLiveScan();
        return;
      }
    }
    state = State.ERROR;
    message = "该频道高清线路暂不可用，请稍后重试";
    clearRecovery();
    cancelPreload();
    notifyChange();
  }

  private void scheduleLiveScan() {
    if (liveScanJob != null) return;
    state = State.BUFFERING;
    bufferSince = 0;
    message = "正在寻找可用的同台线路";
    notifyChange();
    final long expected = token;
    liveScanJob = () -> {
      liveScanJob = null;
      if (!recovering || !session.current(expected) || !live || channel == null) return;
      if (routeProbe == null) routeProbe = new LiveRouteProbe(command -> main.post(command));
      cancelRouteProbe();
      routeProbeBatch = routeProbe.probe(channel.urls, (available, latency) -> {
        if (!recovering || !session.current(expected) || !live) return;
        cancelRouteProbe();
        if (liveScanJob != null) main.removeCallbacks(liveScanJob);
        liveScanJob = null;
        failedLiveRoutes.clear();
        if (route != available) liveStats.switched();
        route = available;
        startLive(true);
      });
      liveScanJob = () -> {
        liveScanJob = null;
        if (recovering && session.current(expected)) scheduleLiveScan();
      };
      main.postDelayed(liveScanJob, LiveRouteProbe.BATCH_BUDGET_MS);
    };
    main.postDelayed(liveScanJob, 2500);
  }

  void retry() {
    clearRecovery();
    failureAt = SystemClock.elapsedRealtime();
    routeAttempts = 0;
    refreshTried = false;
    if (live) {
      failedLiveRoutes.clear();
      route = liveRouteHealth.best(channel.urls, failedLiveRoutes, failureAt);
      startLive(true);
    } else if (content != null) begin(rendered ? position() : resumePosition);
  }

  void route(int index) {
    cancelRouteProbe();
    clearRecovery();
    if (live) {
      if (index >= 0 && index < channel.urls.size()) {
        route = index;
        failureAt = SystemClock.elapsedRealtime();
        routeAttempts = 0;
        startLive(false);
      }
    } else if (content != null
        && index >= 0
        && index < content.episodes.get(episode).routes.size()) {
      List<Route> lines = content.episodes.get(episode).routes;
      long restore =
          lines.get(route).compatibleWith(lines.get(index))
              ? (rendered ? position() : resumePosition)
              : 0;
      route = index;
      failureAt = SystemClock.elapsedRealtime();
      routeAttempts = 0;
      refreshTried = false;
      begin(restore);
    }
  }

  void coordinatePreload() {
    if (preload == null) return;
    boolean allowed = mayPreload();
    preloadLoad.setPreloadAllowed(allowed);
    if (!allowed) {
      if (live && rendered) cancelRouteProbe();
      if ((nextItem != null || !liveWarm.isEmpty()) && !preloadPaused) {
        preloadPaused = true;
        if (!preloadComplete) preloadMessage = "当前播放优先，预加载已暂停";
      }
      if (preloadJob != null) {
        preloadJob.cancel();
        preloadJob = null;
        attemptedNext = "";
      }
      return;
    }
    if (preloadPaused) {
      preloadPaused = false;
      if (nextItem != null || !liveWarm.isEmpty()) preload.invalidate();
    }
    if (live) {
      coordinateLivePreload();
      return;
    }
    if (content == null || episode + 1 >= content.episodes.size()) return;
    Content candidate = content;
    int next = episode + 1;
    String id = candidate.episodes.get(next).id;
    long target =
        PlaybackPolicy.preloadDuration(candidate.key.kind == Kind.SHORT, duration() - position());
    if (nextItem != null && id.equals(attemptedNext)) {
      if (target != preloadDuration) {
        preloadDuration = target;
        preload.invalidate();
      }
      return;
    }
    if (preloadJob != null || id.equals(attemptedNext)) return;
    attemptedNext = id;
    preloadDuration = target;
    preloadMessage = "正在预缓冲下一集";
    final long expected = token;
    preloadJob =
        repo.resolve(
            candidate,
            next,
            0,
            new CatalogRepository.Callback<>() {
              public void result(CatalogRepository.Resolved r) {
                preloadJob = null;
                if (!session.current(expected) || !foreground || speech) return;
                nextResolved = r;
                nextItem =
                    sources.register(new MediaSources.Entry(r.identity(), r.url, r.headers, false));
                cache.protectNext(nextItem.mediaId + "|");
                preload.add(nextItem, playingRank + 1);
                preloadPaused = !mayPreload();
                preload.invalidate();
                notifyChange();
              }

              public void error(String error) {
                preloadJob = null;
                preloadMessage = "下一集未就绪，切换时重试";
                notifyChange();
              }
            });
  }

  void cancelPreload() {
    clearLiveWarm();
    if (preloadLoad != null) preloadLoad.setPreloadAllowed(false);
    if (preloadJob != null) {
      preloadJob.cancel();
      preloadJob = null;
    }
    if (nextItem != null && preload != null) {
      preload.remove(nextItem);
      sources.forget(nextItem.mediaId);
    }
    nextItem = null;
    nextResolved = null;
    preloadComplete = false;
    preloadPaused = false;
    preloadMessage = "";
    attemptedNext = "";
    cache.protectNext("");
    if (focusJob != null) {
      main.removeCallbacks(focusJob);
      focusJob = null;
    }
  }

  void toggle() {
    if (player != null) {
      if (player.getPlayWhenReady()) player.pause();
      else player.play();
      save();
    }
  }

  void seek(long value) {
    if (player != null && !live) {
      cancelPreload();
      player.seekTo(Math.max(0, Math.min(value, duration())));
    }
  }

  void speed(float value, boolean persist) {
    float v = Math.max(.5f, Math.min(2f, value));
    if (persist) settings.edit().putFloat("speed", v).apply();
    if (player != null && !live) player.setPlaybackSpeed(v);
  }

  void save() {
    if (player != null && content != null && rendered && !live)
      repo.save(content, episode, position(), duration());
  }

  void foreground(boolean value) {
    foreground = value;
    if (!value) {
      cancelRouteProbe();
      save();
      cancelPreload();
      if (player != null) player.pause();
    }
  }

  void speech(boolean value) {
    speech = value;
    if (value) {
      cancelRouteProbe();
      cancelPreload();
      if (player != null) player.pause();
    }
  }

  void stop() {
    cancelRouteProbe();
    save();
    finishMetrics();
    clearRecovery();
    token = session.begin();
    if (resolveJob != null) resolveJob.cancel();
    cancelPreload();
    installedToken = 0;
    cache.protectCurrent("");
    if (player != null) {
      player.stop();
      player.clearMediaItems();
    }
    if (currentItem != null && preload != null) {
      preload.remove(currentItem);
      sources.forget(currentItem.mediaId);
    }
    currentItem = null;
    content = null;
    channel = null;
    live = false;
    rendered = false;
    state = State.IDLE;
    notifyChange();
  }

  Set<String> protectedCacheKeys() {
    Set<String> keys = new HashSet<>();
    if (currentItem != null) keys.add(currentItem.mediaId + "|");
    if (nextItem != null) keys.add(nextItem.mediaId + "|");
    return keys;
  }

  void close() {
    cancelRouteProbe();
    if (routeProbe != null) routeProbe.close();
    routeProbe = null;
    save();
    finishMetrics();
    main.removeCallbacksAndMessages(null);
    if (resolveJob != null) resolveJob.cancel();
    cancelPreload();
    if (player != null) {
      player.release();
      preload.release();
    }
    cache.close();
    listener = null;
  }
}
