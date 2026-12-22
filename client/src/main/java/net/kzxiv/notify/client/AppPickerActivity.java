package net.kzxiv.notify.client;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.util.LruCache;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.SearchView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class AppPickerActivity extends Activity
{
    private final ExecutorService appLoader = Executors.newSingleThreadExecutor();
    private final LruCache<String, Drawable> icons = new LruCache<>(48);
    private List<AppEntry> allApps = Collections.emptyList();
    private final List<AppEntry> filteredApps = new ArrayList<>();
    private Set<String> deniedPackages;
    private AppListAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState)
    {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_app_picker);

        if (getActionBar() != null)
            getActionBar().setTitle(R.string.app_picker_title);

        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        deniedPackages = new HashSet<>(
            prefs.getStringSet(AppConstants.PACKAGE_DENY_LIST_PREF_KEY, new HashSet<String>())
        );

        adapter = new AppListAdapter();

        ListView listView = (ListView) findViewById(R.id.appListView);
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((parent, view, position, id) -> {
            AppEntry entry = filteredApps.get(position);
            entry.denied = !entry.denied;
            if (entry.denied)
                deniedPackages.add(entry.packageName);
            else
                deniedPackages.remove(entry.packageName);
            CheckBox checkBox = (CheckBox) view.findViewById(R.id.appCheckBox);
            checkBox.setChecked(entry.denied);
        });

        SearchView searchView = (SearchView) findViewById(R.id.searchView);
        searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener()
        {
            @Override
            public boolean onQueryTextSubmit(String query)
            {
                return false;
            }

            @Override
            public boolean onQueryTextChange(String newText)
            {
                filterApps(newText);
                return true;
            }
        });

        View loading = findViewById(R.id.appListLoading);
        PackageManager pm = getPackageManager();
        Set<String> initiallyDenied = new HashSet<>(deniedPackages);
        appLoader.execute(() -> {
            List<AppEntry> apps = loadInstalledApps(pm, initiallyDenied);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed())
                    return;

                allApps = apps;
                loading.setVisibility(View.GONE);
                filterApps(searchView.getQuery().toString());
            });
        });
    }

    @Override
    protected void onPause()
    {
        super.onPause();
        saveDenylist();
    }

    @Override
    protected void onDestroy()
    {
        appLoader.shutdownNow();
        super.onDestroy();
    }

    private static List<AppEntry> loadInstalledApps(PackageManager pm, Set<String> deniedPackages)
    {
        List<ApplicationInfo> installedApps = pm.getInstalledApplications(0);
        List<AppEntry> apps = new ArrayList<>(installedApps.size());

        for (ApplicationInfo appInfo : installedApps)
        {
            if (Thread.currentThread().isInterrupted())
                return Collections.emptyList();

            AppEntry entry = new AppEntry();
            entry.appName = pm.getApplicationLabel(appInfo).toString();
            entry.packageName = appInfo.packageName;
            entry.applicationInfo = appInfo;
            entry.denied = deniedPackages.contains(appInfo.packageName);
            apps.add(entry);
        }

        Collections.sort(apps, (a, b) -> {
            // Denied apps first, then alphabetical
            if (a.denied != b.denied)
                return a.denied ? -1 : 1;
            return a.appName.compareToIgnoreCase(b.appName);
        });
        return apps;
    }

    private void filterApps(String query)
    {
        filteredApps.clear();
        if (query == null || query.isEmpty())
        {
            filteredApps.addAll(allApps);
        }
        else
        {
            String lowerQuery = query.toLowerCase();
            for (AppEntry entry : allApps)
            {
                if (entry.appName.toLowerCase().contains(lowerQuery)
                    || entry.packageName.toLowerCase().contains(lowerQuery))
                {
                    filteredApps.add(entry);
                }
            }
        }
        adapter.notifyDataSetChanged();
    }

    private void saveDenylist()
    {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        SharedPreferences.Editor editor = prefs.edit();
        editor.putStringSet(AppConstants.PACKAGE_DENY_LIST_PREF_KEY, new HashSet<>(deniedPackages));
        editor.apply();
    }

    private static class AppEntry
    {
        String appName;
        String packageName;
        ApplicationInfo applicationInfo;
        boolean denied;
    }

    private class AppListAdapter extends BaseAdapter
    {
        @Override
        public int getCount()
        {
            return filteredApps.size();
        }

        @Override
        public Object getItem(int position)
        {
            return filteredApps.get(position);
        }

        @Override
        public long getItemId(int position)
        {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent)
        {
            ViewHolder holder;
            if (convertView == null)
            {
                convertView = LayoutInflater.from(AppPickerActivity.this)
                    .inflate(R.layout.app_list_item, parent, false);
                holder = new ViewHolder();
                holder.icon = (ImageView) convertView.findViewById(R.id.appIcon);
                holder.appName = (TextView) convertView.findViewById(R.id.appName);
                holder.packageName = (TextView) convertView.findViewById(R.id.packageName);
                holder.checkBox = (CheckBox) convertView.findViewById(R.id.appCheckBox);
                convertView.setTag(holder);
            }
            else
            {
                holder = (ViewHolder) convertView.getTag();
            }

            AppEntry entry = filteredApps.get(position);
            bindIcon(holder, entry);
            holder.appName.setText(entry.appName);
            holder.packageName.setText(entry.packageName);
            holder.checkBox.setChecked(entry.denied);

            return convertView;
        }

        private void bindIcon(ViewHolder holder, AppEntry entry)
        {
            if (holder.entry == entry)
                return;

            if (holder.iconLoad != null)
                holder.iconLoad.cancel(false);

            holder.entry = entry;
            Drawable cachedIcon = icons.get(entry.packageName);
            holder.icon.setImageDrawable(cachedIcon);
            if (cachedIcon != null)
                return;

            PackageManager pm = getPackageManager();
            holder.iconLoad = appLoader.submit(() -> {
                Drawable icon = pm.getApplicationIcon(entry.applicationInfo);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed())
                        return;

                    icons.put(entry.packageName, icon);
                    // A recycled ListView row may now represent another package.
                    if (holder.entry == entry)
                        holder.icon.setImageDrawable(icon);
                });
            });
        }

        private class ViewHolder
        {
            ImageView icon;
            TextView appName;
            TextView packageName;
            CheckBox checkBox;
            AppEntry entry;
            Future<?> iconLoad;
        }
    }
}
