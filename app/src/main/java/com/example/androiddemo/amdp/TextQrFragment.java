package com.example.androiddemo.amdp;

import android.graphics.drawable.BitmapDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.androiddemo.R;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

public final class TextQrFragment extends Fragment {
    public TextQrFragment() {
        super(R.layout.fragment_text_qr);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        TextQrViewModel model = new ViewModelProvider(this).get(TextQrViewModel.class);
        TextInputLayout inputLayout = view.findViewById(R.id.qr_text_input_layout);
        TextInputEditText input = view.findViewById(R.id.qr_text_input);
        MaterialButton generate = view.findViewById(R.id.qr_generate);
        ImageView image = view.findViewById(R.id.qr_result);

        input.setText(model.getText());
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                model.setText(s.toString());
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        generate.setOnClickListener(button -> model.generate());
        model.getState().observe(getViewLifecycleOwner(), state -> {
            inputLayout.setError(state.error);
            generate.setEnabled(!state.generating);
            generate.setText(state.generating
                    ? R.string.amdp_qr_generating : R.string.amdp_qr_generate);
            if (state.bitmap == null) {
                image.setImageDrawable(null);
                image.setVisibility(View.GONE);
            } else {
                BitmapDrawable drawable = new BitmapDrawable(getResources(), state.bitmap);
                drawable.setFilterBitmap(false);
                drawable.setAntiAlias(false);
                image.setImageDrawable(drawable);
                image.setVisibility(View.VISIBLE);
            }
        });
    }
}
