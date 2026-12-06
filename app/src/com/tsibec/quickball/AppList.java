package com.tsibec.quickball;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class AppList {
    interface Pick { void onPick(String packageName, boolean checked); }

    private static final int CACHE_SIZE = 48;

    private final Context context;
    private final PackageManager manager;
    private final AppCatalog.Mode mode;
    private final List<AppCatalog.App> apps;
    private final List<Entry> visible = new ArrayList<>();
    private final Pick pick;
    private final int iconPx;
    private final LruCache<String, Bitmap> iconCache = new LruCache<>(CACHE_SIZE);
    private final Adapter adapter = new Adapter();
    private final ListView listView;
    private Set<String> selected;
    private String filter = "";

    AppList(LinearLayout page, View header, View footer, AppCatalog.Mode mode, Set<String> selected, Pick pick) {
        context = page.getContext();
        manager = context.getPackageManager();
        this.mode = mode;
        this.selected = selected;
        this.pick = pick;
        iconPx = Ui.dp(context, 34);
        apps = AppCatalog.load(context, mode, mode == AppCatalog.Mode.HIDE
                ? selected : Collections.emptySet());

        listView = new ListView(context);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setVerticalScrollBarEnabled(false);
        listView.setSelector(android.R.color.transparent);
        listView.setCacheColorHint(0);

        if (header != null) listView.addHeaderView(header, null, false);
        listView.addHeaderView(buildSearchRow(), null, false);
        if (footer != null) listView.addFooterView(footer, null, false);

        rebuildVisible();
        listView.setAdapter(adapter);
        page.addView(listView, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1));
    }

    private View buildSearchRow() {
        LinearLayout wrap = Ui.column(context);
        Ui.pad(wrap, 16, 0, 16, 10);
        LinearLayout search = Ui.row(context);
        search.setMinimumHeight(Ui.dp(context, 40));
        Ui.pad(search, 12, 0, 12, 0);
        search.setBackground(Ui.rounded(context, Ui.WHITE, 12));
        search.addView(new IconView(context, IconView.Kind.SEARCH, 0xFF8A939C, 18),
                new LinearLayout.LayoutParams(Ui.dp(context, 18), Ui.dp(context, 24)));
        EditText field = Ui.edit(context, "", "Search apps", 14, InputType.TYPE_CLASS_TEXT, true, query -> {
            filter = query.trim().toLowerCase(Locale.ROOT);
            rebuildVisible();
            adapter.notifyDataSetChanged();
        });
        Ui.pad(field, 8, 6, 0, 6);
        search.addView(field, Ui.weight());
        wrap.addView(search);
        return wrap;
    }

    void setSelected(Set<String> selected) {
        this.selected = selected;
        rebuildVisible();
        adapter.notifyDataSetChanged();
    }

    void clear() {
        iconCache.evictAll();
    }

    private void rebuildVisible() {
        visible.clear();
        if (mode == AppCatalog.Mode.SHARE && filter.isEmpty()) {
            visible.add(new Entry("System Share Sheet", null, ""));
        }
        for (AppCatalog.App app : apps) {
            if (selected.contains(app.packageName) && app.matches(filter)) {
                visible.add(new Entry(app.name, app, app.packageName));
            }
        }
        for (AppCatalog.App app : apps) {
            if (!selected.contains(app.packageName) && app.matches(filter)) {
                visible.add(new Entry(app.name, app, app.packageName));
            }
        }
        if (visible.isEmpty()) {
            visible.add(null);
        }
    }

    private Bitmap loadIcon(AppCatalog.App app) {
        Bitmap cached = iconCache.get(app.packageName);
        if (cached != null) return cached;
        Drawable drawable = app.icon(manager);
        Bitmap bitmap = Bitmap.createBitmap(iconPx, iconPx, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        drawable.setBounds(0, 0, iconPx, iconPx);
        drawable.draw(canvas);
        iconCache.put(app.packageName, bitmap);
        return bitmap;
    }

    private GradientDrawable cardRowBackground(int position, int count) {
        float r = Ui.dp(context, 16);
        boolean first = position == 0;
        boolean last = position == count - 1;
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Ui.WHITE);
        float top = first ? r : 0;
        float bottom = last ? r : 0;
        bg.setCornerRadii(new float[]{top, top, top, top, bottom, bottom, bottom, bottom});
        return bg;
    }

    private static final class Entry {
        final String name;
        final AppCatalog.App app;
        final String packageName;

        Entry(String name, AppCatalog.App app, String packageName) {
            this.name = name;
            this.app = app;
            this.packageName = packageName;
        }
    }

    private static final class Holder {
        final LinearLayout container;
        final LinearLayout card;
        final LinearLayout row;
        final View divider;
        final ImageView icon;
        final IconView shareIcon;
        final TextView title;
        final FrameLayout mark;
        final IconView check;

        Holder(LinearLayout container, LinearLayout card, LinearLayout row, View divider, ImageView icon,
               IconView shareIcon, TextView title, FrameLayout mark, IconView check) {
            this.container = container;
            this.card = card;
            this.row = row;
            this.divider = divider;
            this.icon = icon;
            this.shareIcon = shareIcon;
            this.title = title;
            this.mark = mark;
            this.check = check;
        }
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return visible.size(); }
        @Override public Object getItem(int position) { return visible.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override public View getView(int position, View convertView, ViewGroup parent) {
            Holder holder;
            if (convertView == null) {
                LinearLayout container = Ui.column(context);
                Ui.pad(container, 16, 0, 16, 0);
                LinearLayout card = Ui.column(context);
                card.setClipToOutline(true);
                container.addView(card);

                View divider = new View(context);
                divider.setBackgroundColor(Ui.SEPARATOR);
                card.addView(divider, new LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(context, 1)));

                LinearLayout row = Ui.row(context);
                Ui.pad(row, 14, 10, 14, 10);

                FrameLayout iconBox = new FrameLayout(context);
                LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(iconPx, iconPx);
                iconParams.rightMargin = Ui.dp(context, 12);
                ImageView icon = new ImageView(context);
                icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                IconView shareIcon = new IconView(context, IconView.Kind.SHARE, Ui.ACCENT, 21);
                iconBox.addView(icon, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
                iconBox.addView(shareIcon, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
                row.addView(iconBox, iconParams);

                TextView title = Ui.bold(context, "", 15, Ui.INK);
                Ui.ellipsize(title);
                title.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                row.addView(title, Ui.weight());

                FrameLayout mark = new FrameLayout(context);
                IconView check = new IconView(context, IconView.Kind.CHECK, Ui.WHITE, 14);
                mark.addView(check, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH, Gravity.CENTER));
                row.addView(mark, new LinearLayout.LayoutParams(Ui.dp(context, 22), Ui.dp(context, 22)));

                card.addView(row);
                holder = new Holder(container, card, row, divider, icon, shareIcon, title, mark, check);
                container.setTag(holder);
            } else {
                holder = (Holder) convertView.getTag();
            }

            Entry entry = visible.get(position);
            holder.card.setBackground(cardRowBackground(position, visible.size()));
            holder.divider.setVisibility(position > 0 && entry != null ? View.VISIBLE : View.GONE);

            if (entry == null) {
                holder.icon.setVisibility(View.GONE);
                holder.shareIcon.setVisibility(View.GONE);
                holder.mark.setVisibility(View.GONE);
                holder.title.setGravity(Gravity.CENTER);
                holder.title.setTextColor(Ui.SUB);
                holder.title.setTextSize(14);
                holder.title.setText(filter.isEmpty() ? "No apps available" : "No matching apps");
                holder.row.setOnClickListener(null);
                holder.row.setClickable(false);
                return holder.container;
            }

            holder.title.setGravity(Gravity.START);
            holder.title.setTextColor(Ui.INK);
            holder.title.setTextSize(15);
            holder.title.setText(entry.name);

            if (entry.app == null) {
                holder.icon.setVisibility(View.GONE);
                holder.shareIcon.setVisibility(View.VISIBLE);
            } else {
                holder.shareIcon.setVisibility(View.GONE);
                holder.icon.setVisibility(View.VISIBLE);
                holder.icon.setImageBitmap(loadIcon(entry.app));
            }

            boolean checked = selected.contains(entry.packageName);
            if (mode == AppCatalog.Mode.HIDE || checked) {
                holder.mark.setVisibility(View.VISIBLE);
                holder.mark.setBackground(checked ? Ui.rounded(context, Ui.ACCENT, 6)
                        : Ui.outline(context, Ui.WHITE, 6, 0xFFB8C1CA));
                holder.check.setVisibility(checked ? View.VISIBLE : View.GONE);
                holder.row.setStateDescription(checked ? "Checked" : "Unchecked");
            } else {
                holder.mark.setVisibility(View.GONE);
                holder.row.setStateDescription(null);
            }

            holder.row.setContentDescription(entry.name);
            Ui.click(holder.row, () -> pick.onPick(entry.packageName, !checked));
            return holder.container;
        }
    }
}
