package com.example.androiddemo.amdp;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.pressBack;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.closeSoftKeyboard;
import static androidx.test.espresso.action.ViewActions.replaceText;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.isRoot;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static org.hamcrest.Matchers.not;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.os.SystemClock;
import android.view.View;
import android.widget.ImageView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.espresso.UiController;
import androidx.test.espresso.ViewAction;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.androiddemo.MainActivity;
import com.example.androiddemo.R;
import com.google.android.material.textfield.TextInputLayout;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

import org.hamcrest.Matcher;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class TextQrFlowTest {
    @Test
    public void homeEntryGeneratesOriginalTextAndClearsStaleImage() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            onView(withId(R.id.btn_amdp_qr)).perform(click());
            String text = "  中文 Demo\n你好 😀  ";
            generate(text);
            assertDecodedText(text);
            onView(withId(R.id.qr_text_input)).perform(replaceText("新内容"), closeSoftKeyboard());
            onView(withId(R.id.qr_result)).check(matches(not(isDisplayed())));
            onView(withId(R.id.qr_generate)).perform(click());
            onView(isRoot()).perform(waitForImage());
            assertDecodedText("新内容");
            pressBack();
            onView(withId(R.id.btn_amdp_qr)).check(matches(isDisplayed()));
        }
    }

    @Test
    public void validatesInputAndKeepsResultAcrossRecreation() {
        try (ActivityScenario<TextQrActivity> scenario = ActivityScenario.launch(TextQrActivity.class)) {
            onView(withId(R.id.qr_generate)).perform(click());
            assertInputError();
            onView(withId(R.id.qr_text_input)).perform(
                    replaceText(new String(new char[171]).replace("\0", "中")), closeSoftKeyboard());
            onView(withId(R.id.qr_generate)).perform(click());
            assertInputError();
            generate("旋转后保留\n二维码");
            scenario.recreate();
            onView(isRoot()).perform(waitForImage());
            assertDecodedText("旋转后保留\n二维码");
        }
    }

    private static void generate(String text) {
        onView(withId(R.id.qr_text_input)).perform(replaceText(text), closeSoftKeyboard());
        onView(withId(R.id.qr_generate)).perform(click());
        onView(isRoot()).perform(waitForImage());
    }

    private static void assertInputError() {
        onView(withId(R.id.qr_text_input_layout)).check((view, error) -> {
            if (error != null) throw error;
            assertNotNull(((TextInputLayout) view).getError());
        });
        onView(withId(R.id.qr_result)).check(matches(not(isDisplayed())));
    }

    private static void assertDecodedText(String text) {
        onView(withId(R.id.qr_result)).check((view, error) -> {
            if (error != null) throw error;
            Bitmap bitmap = ((BitmapDrawable) ((ImageView) view).getDrawable()).getBitmap();
            assertEquals(512, bitmap.getWidth());
            assertEquals(512, bitmap.getHeight());
            int[] pixels = new int[512 * 512];
            bitmap.getPixels(pixels, 0, 512, 0, 0, 512, 512);
            try {
                assertEquals(text, new QRCodeReader().decode(new BinaryBitmap(
                        new HybridBinarizer(new RGBLuminanceSource(512, 512, pixels)))).getText());
            } catch (Exception failure) {
                throw new AssertionError("二维码图片未能还原原始文本", failure);
            }
        });
    }

    private static ViewAction waitForImage() {
        return new ViewAction() {
            @Override public Matcher<View> getConstraints() { return isRoot(); }
            @Override public String getDescription() { return "等待二维码生成完成"; }
            @Override public void perform(UiController controller, View root) {
                long deadline = SystemClock.uptimeMillis() + 5000;
                do {
                    ImageView image = root.findViewById(R.id.qr_result);
                    if (image != null && image.getVisibility() == View.VISIBLE
                            && image.getDrawable() != null) return;
                    controller.loopMainThreadForAtLeast(50);
                } while (SystemClock.uptimeMillis() < deadline);
                throw new AssertionError("二维码生成超时");
            }
        };
    }
}
