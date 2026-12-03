package com.xoeris.android.app.musify.dialog;

import android.app.Dialog;
import android.os.Bundle;
import android.os.Environment;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.xoeris.android.app.musify.R;
import xime.media.ui.OrbitLayout;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import xime.ui.utils.Window;

public class PlaylistImageCoverImporterBottomSheetDialog extends BottomSheetDialogFragment {

    public interface OnFileSelectedListener {
        void onFileSelected(File file);
    }

    private OnFileSelectedListener listener;
    private File currentDir;
    private OrbitLayout recyclerView;
    private xime.ui.view.TextView currentPathText;
    private List<File> files = new ArrayList<>();

    public static PlaylistImageCoverImporterBottomSheetDialog newInstance(OnFileSelectedListener listener) {
        PlaylistImageCoverImporterBottomSheetDialog fragment = new PlaylistImageCoverImporterBottomSheetDialog();
        fragment.listener = listener;
        return fragment;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setStyle(STYLE_NORMAL, R.style.CustomBottomSheetDialogTheme);
    }

    @Override
    public void onStart() {
        super.onStart();
        Dialog dialog = getDialog();
        if (dialog != null) {
            View bottomSheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (bottomSheet != null) {
                bottomSheet.setBackgroundResource(android.R.color.transparent);
                bottomSheet.setElevation(0.0f);
            }
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.bottom_sheet_panel_importer, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        
        if (getDialog() != null && getDialog().getWindow() != null) {
            Window.applyGlassToPanel(getDialog().getWindow().getDecorView(), getActivity().getWindow().getDecorView());
        }

        xime.ui.view.TextView title = view.findViewById(R.id.importerTitle);
        title.setText("Select Playlist Cover");

        currentPathText = view.findViewById(R.id.currentPathText);
        recyclerView = view.findViewById(R.id.recyclerViewFiles);
        recyclerView.setLayoutManager(new LinearLayoutManager(getContext()));

        currentDir = Environment.getExternalStorageDirectory();
        loadFiles();
    }

    private void loadFiles() {
        currentPathText.setText(currentDir.getAbsolutePath());
        File[] allFiles = currentDir.listFiles();
        files.clear();

        if (currentDir.getParentFile() != null && !currentDir.getAbsolutePath().equals("/")) {
            files.add(new File(currentDir.getParent(), ".."));
        }

        if (allFiles != null) {
            Arrays.sort(allFiles, (f1, f2) -> {
                if (f1.isDirectory() && !f2.isDirectory()) return -1;
                if (!f1.isDirectory() && f2.isDirectory()) return 1;
                return f1.getName().compareToIgnoreCase(f2.getName());
            });

            for (File f : allFiles) {
                if (f.isDirectory() || isImageFile(f)) {
                    files.add(f);
                }
            }
        }
        
        recyclerView.setAdapter(new FileAdapter());
    }

    private boolean isImageFile(File f) {
        String name = f.getName().toLowerCase();
        return name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png") || name.endsWith(".webp");
    }

    private class FileAdapter extends RecyclerView.Adapter<FileAdapter.ViewHolder> {
        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_importer_file, parent, false);
            return new ViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            File file = files.get(position);
            holder.name.setText(file.getName().equals("..") ? "Parent Folder" : file.getName());
            
            if (file.isDirectory() || file.getName().equals("..")) {
                holder.icon.setImageResource(R.drawable.ic_library);
                holder.info.setText("Folder");
            } else {
                holder.icon.setImageResource(R.drawable.ic_album);
                holder.info.setText(formatSize(file.length()));
            }

            holder.itemView.setOnClickListener(v -> {
                if (file.getName().equals("..")) {
                    currentDir = currentDir.getParentFile();
                    loadFiles();
                } else if (file.isDirectory()) {
                    currentDir = file;
                    loadFiles();
                } else {
                    if (listener != null) {
                        listener.onFileSelected(file);
                    }
                    dismiss();
                }
            });
        }

        @Override
        public int getItemCount() {
            return files.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            ImageView icon;
            xime.ui.view.TextView name, info;
            ViewHolder(View v) {
                super(v);
                icon = v.findViewById(R.id.fileIcon);
                name = v.findViewById(R.id.fileName);
                info = v.findViewById(R.id.fileInfo);
            }
        }
    }

    private String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        int exp = (int) (Math.log(bytes) / Math.log(1024));
        char pre = "KMGTPE".charAt(exp-1);
        return String.format(java.util.Locale.US, "%.1f %sB", bytes / Math.pow(1024, exp), pre);
    }
}
