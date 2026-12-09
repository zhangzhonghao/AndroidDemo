package com.example.androiddemo.iot;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.androiddemo.R;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class BeaconScanAdapter extends RecyclerView.Adapter<BeaconScanAdapter.ViewHolder> {

    private final List<BeaconItem> items = new ArrayList<>();
    private final SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());

    public void submitList(@NonNull List<BeaconItem> newItems) {
        items.clear();
        items.addAll(newItems);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_iot_beacon, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        BeaconItem item = items.get(position);
        String typeLabel = item.isOwnBeacon
                ? item.beaconType + " [本应用信标]"
                : item.beaconType;
        holder.tvType.setText(typeLabel);
        int typeColor = item.isOwnBeacon
                ? ContextCompat.getColor(holder.itemView.getContext(), R.color.green)
                : ContextCompat.getColor(holder.itemView.getContext(), R.color.on_surface);
        holder.tvType.setTextColor(typeColor);

        String rssiText = item.estimatedDistanceMeters >= 0
                ? String.format(Locale.US, "%d dBm · 约 %.2f m", item.rssi, item.estimatedDistanceMeters)
                : String.format(Locale.US, "%d dBm", item.rssi);
        holder.tvRssi.setText(rssiText);

        holder.tvPrimary.setText(item.primaryInfo);
        holder.tvSecondary.setText(item.secondaryInfo);

        String time = timeFormat.format(new Date(item.lastSeenMillis));
        holder.tvMeta.setText(String.format(Locale.US, "MAC：%s   更新：%s", item.macAddress, time));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static final class ViewHolder extends RecyclerView.ViewHolder {
        final TextView tvType;
        final TextView tvRssi;
        final TextView tvPrimary;
        final TextView tvSecondary;
        final TextView tvMeta;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            tvType = itemView.findViewById(R.id.tv_beacon_type);
            tvRssi = itemView.findViewById(R.id.tv_beacon_rssi);
            tvPrimary = itemView.findViewById(R.id.tv_beacon_primary);
            tvSecondary = itemView.findViewById(R.id.tv_beacon_secondary);
            tvMeta = itemView.findViewById(R.id.tv_beacon_meta);
        }
    }
}
