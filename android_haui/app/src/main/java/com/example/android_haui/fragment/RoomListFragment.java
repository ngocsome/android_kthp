package com.example.android_haui.fragment;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.View;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.example.android_haui.R;
import com.example.android_haui.activity.RoomDetailActivity;
import com.example.android_haui.adapter.RoomAdapter;
import com.example.android_haui.database.DatabaseHelper;
import com.example.android_haui.model.Room;
import com.example.android_haui.receiver.ScheduleReceiver;
import com.example.android_haui.utils.Constants;

import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class RoomListFragment extends Fragment {
    private static final String[] FILTERS = {
            "ALL", Constants.EMPTY, Constants.IN_USE, Constants.MAINTENANCE
    };
    private static final int[] COLORS = {
            0xFF526078, 0xFF29965C, 0xFF3264BB, 0xFFB77B18
    };
    private final Handler main = new Handler(Looper.getMainLooper());
    private ExecutorService reader;
    private int generation;
    private int selected;
    private EditText search;
    private ListView list;
    private TextView count, empty;
    private TextView[] buttons;
    private RoomAdapter adapter;
    private final ArrayList<Room> all = new ArrayList<>();
    private final ArrayList<Room> filtered = new ArrayList<>();

    public RoomListFragment() {
        super(R.layout.fragment_room_list);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        super.onViewCreated(view, state);
        reader = Executors.newSingleThreadExecutor();
        search = view.findViewById(R.id.edtSearchRoom);
        list = view.findViewById(R.id.lvRoomList);
        count = view.findViewById(R.id.txtRoomCount);
        empty = view.findViewById(R.id.txtEmpty);
        buttons = new TextView[]{
                view.findViewById(R.id.btnFilterAll),
                view.findViewById(R.id.btnFilterEmpty),
                view.findViewById(R.id.btnFilterInUse),
                view.findViewById(R.id.btnFilterMaintenance)
        };
        if (state != null) selected = state.getInt("room_filter", 0);
        adapter = new RoomAdapter(requireContext(), filtered);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, row, position, id) ->
                RoomDetailActivity.open(requireContext(), filtered.get(position).getRoomCode()));
        for (int i = 0; i < buttons.length; i++) {
            final int index = i;
            buttons[i].setOnClickListener(v -> {
                selected = index;
                updateFilterUI();
                filterRooms();
            });
        }
        updateFilterUI();
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int n, int after) {
            }

            @Override
            public void afterTextChanged(Editable s) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int n) {
                filterRooms();
            }
        });

        // Giá trị khởi tạo kích hoạt lần đọc đầu tiên. Khi View bị hủy,
        // LiveData tự gỡ observer. Khi quay lại sẽ nhận thay đổi mới nhất.
        ScheduleReceiver.roomChanges().observe(getViewLifecycleOwner(), ignored -> loadRooms());
    }

    private void loadRooms() {
        final Context app = requireContext().getApplicationContext();
        final int request = ++generation;
        reader.execute(() -> {
            final ArrayList<Room> rooms;
            try (DatabaseHelper db = new DatabaseHelper(app)) {
                rooms = db.getAllRooms();
            } catch (RuntimeException error) {
                Log.e("RoomListFragment", "Cannot read rooms", error);
                main.post(() -> {
                    if (request == generation && getView() != null)
                        Toast.makeText(app, "Không thể tải danh sách phòng", Toast.LENGTH_SHORT).show();
                });
                return;
            }
            main.post(() -> {
                // Bỏ kết quả cũ nếu có lần đọc mới hơn hoặc View đã bị hủy.
                if (request != generation || getView() == null) return;
                all.clear();
                all.addAll(rooms);
                filterRooms();
            });
        });
    }

    private void updateFilterUI() {
        for (int i = 0; i < buttons.length; i++) {
            buttons[i].setBackgroundResource(i == selected
                    ? R.drawable.bg_filter_selected : R.drawable.bg_filter_normal);
            buttons[i].setTextColor(i == selected ? 0xFFFFFFFF : COLORS[i]);
        }
    }

    private void filterRooms() {
        String keyword = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        filtered.clear();
        for (Room room : all) {
            if ((selected == 0 || FILTERS[selected].equals(room.getStatus()))
                    && room.getRoomCode().toLowerCase(Locale.ROOT).contains(keyword)) {
                filtered.add(room);
            }
        }
        adapter.notifyDataSetChanged();
        count.setText(filtered.size() + " phòng học");
        empty.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
        list.setVisibility(filtered.isEmpty() ? View.GONE : View.VISIBLE);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle state) {
        state.putInt("room_filter", selected);
        super.onSaveInstanceState(state);
    }

    @Override
    public void onDestroyView() {
        generation++;
        reader.shutdownNow();
        main.removeCallbacksAndMessages(null);
        list.setAdapter(null);
        adapter = null;
        buttons = null;
        list = null;
        search = null;
        count = empty = null;
        all.clear();
        filtered.clear();
        super.onDestroyView();
    }
}
