package io.github.weizuo909.suixintheatre;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import androidx.lifecycle.Observer;
import androidx.recyclerview.widget.*;
import java.util.*;

/** Fullscreen TV channel browser: categories and search stay over the playing video. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
class LiveChannelDrawer extends LinearLayout {
  final TheatreActivity host;
  final TheatreUi ui;
  final EditText search;
  final LinearLayout groups;
  final RecyclerView channels;
  final ChannelAdapter adapter;
  final TextView empty;
  final Observer<List<LiveCatalog.Channel>> catalogue = ignored -> refresh();
  String group;

  LiveChannelDrawer(TheatreActivity host) {
    super(host);
    this.host = host;
    ui = host.ui;
    group = host.model.focus.getOrDefault("live:group", LiveCatalog.GROUPS[0]);
    if (!Arrays.asList(LiveCatalog.GROUPS).contains(group)) group = LiveCatalog.GROUPS[0];
    setTag("live-channel-drawer");
    setOrientation(VERTICAL);
    setPadding(ui.dp(14), ui.dp(15), ui.dp(14), ui.dp(12));
    setBackground(ui.background(ui.dark ? 0xff08182c : 0xfff6f9fc, 0, 0));
    // Consume empty-panel clicks so they cannot activate the video controls underneath.
    setClickable(true);

    LinearLayout heading = ui.row();
    TextView title = ui.text("直播频道", 20, true);
    heading.addView(title, new LayoutParams(0, -2, 1));
    heading.addView(ui.button("返回画面", host::closeLiveChannels));
    addView(heading);
    ui.gap(this, 12);

    LinearLayout searchRow = ui.row();
    search = new EditText(host);
    search.setTag("live-channel-search");
    search.setSingleLine(true);
    search.setHint("查找频道名称");
    search.setTextSize(ui.sp(15));
    search.setTextColor(ui.TEXT);
    search.setHintTextColor(ui.MUTED);
    search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
    search.setPadding(ui.dp(10), ui.dp(5), ui.dp(10), ui.dp(5));
    search.setBackground(ui.background(ui.PANEL, 7, ui.BORDER));
    search.addTextChangedListener(new TextWatcher() {
      public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
      public void onTextChanged(CharSequence text, int start, int before, int count) { refresh(); }
      public void afterTextChanged(Editable text) {}
    });
    searchRow.addView(search, new LayoutParams(0, ui.dp(40), 1));
    search.setOnEditorActionListener((view, action, event) -> {
      if (action != EditorInfo.IME_ACTION_SEARCH && (event == null || event.getKeyCode() != KeyEvent.KEYCODE_ENTER)) return false;
      submit(Collections.singletonList(search.getText().toString()));
      return true;
    });
    TextView voice = ui.button("语音", () -> host.voice(search, true, this::submit));
    voice.setTag("live-channel-voice");
    LayoutParams voiceSize = new LayoutParams(ui.dp(58), ui.dp(40));
    voiceSize.leftMargin = ui.dp(6);
    searchRow.addView(voice, voiceSize);
    addView(searchRow);
    ui.gap(this, 10);

    groups = ui.row();
    for (String name : LiveCatalog.GROUPS) {
      TextView button = ui.button(name, () -> {
        group = name;
        host.model.focus.put("live:group", name);
        refresh();
      });
      button.setTag("live-group:" + name);
      LayoutParams size = new LayoutParams(0, ui.dp(38), 1);
      size.rightMargin = ui.dp(4);
      groups.addView(button, size);
    }
    addView(groups);
    ui.gap(this, 9);

    empty = ui.text("正在读取频道", 13, false);
    empty.setTextColor(ui.MUTED);
    addView(empty);
    channels = new RecyclerView(host);
    channels.setTag("live-channel-list");
    channels.setLayoutManager(new LinearLayoutManager(host));
    channels.setItemAnimator(null);
    adapter = new ChannelAdapter();
    channels.setAdapter(adapter);
    addView(channels, new LayoutParams(-1, 0, 1));
    host.model.channelsState.observe(host, catalogue);
    refresh();
  }

  static boolean matches(LiveCatalog.Channel channel, String group, String query) {
    if (!query.isEmpty()) return !LiveChannelMatcher.rank(Collections.singletonList(channel), Collections.singletonList(query)).isEmpty();
    return channel.group.equals(group);
  }

  void refresh() {
    if (adapter == null) return;
    String query = search.getText().toString().trim();
    List<LiveCatalog.Channel> found = new ArrayList<>();
    if (query.isEmpty()) {
      for (LiveCatalog.Channel channel : host.model.channels) if (channel.group.equals(group)) found.add(channel);
    } else for (LiveChannelMatcher.Match match : LiveChannelMatcher.rank(host.model.channels, Collections.singletonList(query)))
      found.add(match.channel);
    adapter.items = found;
    adapter.notifyDataSetChanged();
    empty.setText(host.model.channels.isEmpty() ? "正在读取频道" : "没有找到频道");
    empty.setVisibility(found.isEmpty() ? VISIBLE : GONE);
    for (int i = 0; i < groups.getChildCount(); i++)
      groups.getChildAt(i).setSelected(("live-group:" + group).equals(groups.getChildAt(i).getTag()));
  }

  void focusSearch(boolean requested) {
    if (requested) search.requestFocus();
    else {
      View category = groups.getChildAt(Arrays.asList(LiveCatalog.GROUPS).indexOf(group));
      category.requestFocus();
      String last = host.model.focus.get("live:focus:" + group);
      if (last == null) return;
      for (int i = 0; i < adapter.items.size(); i++) {
        if (!adapter.items.get(i).name.equals(last)) continue;
        channels.scrollToPosition(i);
        final int position = i;
        channels.post(() -> {
          if (!isAttachedToWindow() || !category.hasFocus()) return;
          RecyclerView.ViewHolder row = channels.findViewHolderForAdapterPosition(position);
          if (row != null) row.itemView.requestFocus();
        });
        break;
      }
    }
  }

  void submit(List<String> spoken) {
    if (!isAttachedToWindow() || spoken.isEmpty()) return;
    List<LiveChannelMatcher.Match> found = LiveChannelMatcher.rank(host.model.channels, spoken);
    LiveCatalog.Channel certain = LiveChannelMatcher.certain(found);
    ((android.view.inputmethod.InputMethodManager) host.getSystemService(android.content.Context.INPUT_METHOD_SERVICE))
        .hideSoftInputFromWindow(search.getWindowToken(), 0);
    if (certain != null) {
      playChannel(certain);
      return;
    }
    adapter.items = new ArrayList<>();
    for (LiveChannelMatcher.Match match : found) adapter.items.add(match.channel);
    adapter.notifyDataSetChanged();
    empty.setText(found.isEmpty() ? (host.model.channels.isEmpty() ? "频道尚未加载，请稍后重试" : "没有找到对应频道") : "请选择要播放的频道");
    empty.setVisibility(VISIBLE);
    if (!found.isEmpty()) {
      channels.scrollToPosition(0);
      channels.post(() -> {
        if (!isAttachedToWindow()) return;
        RecyclerView.ViewHolder first = channels.findViewHolderForAdapterPosition(0);
        if (first != null) first.itemView.requestFocus();
      });
    }
  }

  void playChannel(LiveCatalog.Channel channel) {
    host.model.focus.put("live:group", channel.group);
    host.model.focus.put("live:focus:" + channel.group, channel.name);
    host.model.playback.playLive(channel, 0);
    host.closeLiveChannels();
  }

  void close() {
    host.model.channelsState.removeObserver(catalogue);
    channels.setAdapter(null);
  }

  final class ChannelAdapter extends RecyclerView.Adapter<ChannelHolder> {
    List<LiveCatalog.Channel> items = Collections.emptyList();

    public ChannelHolder onCreateViewHolder(ViewGroup parent, int type) {
      TextView button = ui.button("", () -> {});
      button.setGravity(Gravity.CENTER_VERTICAL);
      button.setPadding(ui.dp(10), 0, ui.dp(10), 0);
      RecyclerView.LayoutParams size = new RecyclerView.LayoutParams(-1, ui.dp(43));
      size.bottomMargin = ui.dp(4);
      button.setLayoutParams(size);
      return new ChannelHolder(button);
    }

    public void onBindViewHolder(ChannelHolder holder, int position) {
      LiveCatalog.Channel channel = items.get(position);
      holder.button.setText(LiveCatalog.displayName(channel.name));
      holder.button.setTag("live-channel:" + channel.group + ":" + channel.name);
      holder.button.setSelected(LiveFragment.sameChannel(host.model.playback.channel, channel));
      holder.button.setOnClickListener(view -> playChannel(channel));
      holder.button.setOnFocusChangeListener((view, focused) -> {
        if (focused) host.model.focus.put("live:focus:" + channel.group, channel.name);
      });
    }

    public int getItemCount() { return items.size(); }
  }

  static final class ChannelHolder extends RecyclerView.ViewHolder {
    final TextView button;
    ChannelHolder(TextView button) { super(button); this.button = button; }
  }
}
