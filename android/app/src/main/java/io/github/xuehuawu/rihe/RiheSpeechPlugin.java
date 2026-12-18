package io.github.xuehuawu.rihe;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognitionService;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import androidx.activity.result.ActivityResult;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;
import java.util.ArrayList;
import java.util.List;

/**
 * 日和的语音识别插件：
 * - start/stop：按住说话，边说边通过 "partial" 事件回传文字，松开后返回整句；
 * - 出错时返回真实的错误码（E1~E15 → network / no-speech / language 等）；
 * - popup：打开系统自带的语音输入面板（有些国产手机只有这个能用）；
 * - info：列出手机上的语音识别服务，方便排查。
 */
@CapacitorPlugin(name = "RiheSpeech", permissions = { @Permission(strings = { Manifest.permission.RECORD_AUDIO }, alias = "mic") })
public class RiheSpeechPlugin extends Plugin {

    private SpeechRecognizer recognizer;
    private PluginCall current;
    private String lastPartial = "";

    @PluginMethod
    public void info(PluginCall call) {
        PackageManager pm = getContext().getPackageManager();
        JSObject ret = new JSObject();
        ret.put("available", SpeechRecognizer.isRecognitionAvailable(getContext()));
        boolean onDevice = false;
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                onDevice = SpeechRecognizer.isOnDeviceRecognitionAvailable(getContext());
            } catch (Exception ignored) {}
        }
        ret.put("onDevice", onDevice);
        JSArray services = new JSArray();
        try {
            List<ResolveInfo> list = pm.queryIntentServices(new Intent(RecognitionService.SERVICE_INTERFACE), 0);
            for (ResolveInfo ri : list) {
                if (ri.serviceInfo != null) services.put(ri.serviceInfo.packageName + "/" + ri.serviceInfo.name);
            }
        } catch (Exception ignored) {}
        ret.put("services", services);
        String def = null;
        try {
            def = Settings.Secure.getString(getContext().getContentResolver(), "voice_recognition_service");
        } catch (Exception ignored) {}
        ret.put("defaultService", def == null ? "" : def);
        String panel = "";
        try {
            ResolveInfo act = pm.resolveActivity(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH), 0);
            if (act != null && act.activityInfo != null) panel = act.activityInfo.packageName;
        } catch (Exception ignored) {}
        ret.put("panel", panel);
        ret.put("mic", getPermissionState("mic").toString());
        ret.put("sdk", Build.VERSION.SDK_INT);
        ret.put("device", Build.MANUFACTURER + " " + Build.MODEL);
        call.resolve(ret);
    }

    @PluginMethod
    public void checkMic(PluginCall call) {
        JSObject r = new JSObject();
        r.put("mic", getPermissionState("mic").toString());
        call.resolve(r);
    }

    @PluginMethod
    public void requestMic(PluginCall call) {
        if (getPermissionState("mic") == PermissionState.GRANTED) {
            checkMic(call);
            return;
        }
        requestPermissionForAlias("mic", call, "micResult");
    }

    @PermissionCallback
    private void micResult(PluginCall call) {
        checkMic(call);
    }

    @PluginMethod
    public void start(final PluginCall call) {
        if (getPermissionState("mic") != PermissionState.GRANTED) {
            call.reject("没有麦克风权限", "not-allowed");
            return;
        }
        final String lang = call.getString("language", "zh-CN");
        final String service = call.getString("service", null);
        final boolean onDevice = Boolean.TRUE.equals(call.getBoolean("onDevice", false));
        if (!onDevice && service == null && !SpeechRecognizer.isRecognitionAvailable(getContext())) {
            call.reject("这部手机没有语音识别服务", "no-service");
            return;
        }
        getActivity().runOnUiThread(() -> {
            rejectCurrent("被新的识别打断", "busy");
            destroyRecognizer();
            try {
                ComponentName cn = service != null && service.contains("/") ? ComponentName.unflattenFromString(service) : null;
                if (onDevice && Build.VERSION.SDK_INT >= 31) {
                    // 安卓 12 起系统自带的离线识别（不需要联网，也不依赖 Google 服务）
                    recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(getActivity());
                } else {
                    recognizer = cn != null
                        ? SpeechRecognizer.createSpeechRecognizer(getActivity(), cn)
                        : SpeechRecognizer.createSpeechRecognizer(getActivity());
                }
            } catch (Exception e) {
                call.reject("创建语音识别失败：" + e.getMessage(), "client");
                return;
            }
            current = call;
            lastPartial = "";
            recognizer.setRecognitionListener(new Listener());
            Intent it = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            it.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            it.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang);
            it.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang);
            it.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            it.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            it.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getContext().getPackageName());
            // 按住期间停顿一下不要立刻结束
            it.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 5000L);
            it.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 4000L);
            try {
                recognizer.startListening(it);
            } catch (Exception e) {
                rejectCurrent("启动语音识别失败：" + e.getMessage(), "client");
            }
        });
    }

    @PluginMethod
    public void stop(PluginCall call) {
        getActivity().runOnUiThread(() -> {
            if (recognizer != null) {
                try {
                    recognizer.stopListening();
                } catch (Exception ignored) {}
            }
        });
        call.resolve();
    }

    @PluginMethod
    public void cancel(PluginCall call) {
        getActivity().runOnUiThread(() -> {
            if (recognizer != null) {
                try {
                    recognizer.cancel();
                } catch (Exception ignored) {}
            }
            rejectCurrent("已取消", "cancelled");
        });
        call.resolve();
    }

    @PluginMethod
    public void popup(PluginCall call) {
        Intent it = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        it.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        it.putExtra(RecognizerIntent.EXTRA_LANGUAGE, call.getString("language", "zh-CN"));
        it.putExtra(RecognizerIntent.EXTRA_PROMPT, call.getString("prompt", "说出你的日程"));
        it.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        if (it.resolveActivity(getContext().getPackageManager()) == null) {
            call.reject("这部手机没有系统语音输入面板", "no-panel");
            return;
        }
        try {
            startActivityForResult(call, it, "popupResult");
        } catch (Exception e) {
            call.reject("打开系统语音面板失败：" + e.getMessage(), "no-panel");
        }
    }

    @ActivityCallback
    private void popupResult(PluginCall call, ActivityResult result) {
        if (call == null) return;
        if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
            ArrayList<String> m = result.getData().getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            JSObject r = new JSObject();
            r.put("text", m != null && !m.isEmpty() ? m.get(0) : "");
            call.resolve(r);
        } else {
            call.reject("没有识别结果", result.getResultCode() == Activity.RESULT_CANCELED ? "cancelled" : "no-speech");
        }
    }

    @Override
    protected void handleOnDestroy() {
        destroyRecognizer();
        super.handleOnDestroy();
    }

    private class Listener implements RecognitionListener {

        @Override
        public void onReadyForSpeech(Bundle params) {
            notifyListeners("ready", new JSObject());
        }

        @Override
        public void onBeginningOfSpeech() {}

        @Override
        public void onRmsChanged(float rmsdB) {
            /* 音量，页面用来画波形；限一下频率 */
            long now = System.currentTimeMillis();
            if (now - lastLevel < 70) return;
            lastLevel = now;
            JSObject o = new JSObject();
            o.put("v", rmsdB);
            notifyListeners("level", o);
        }

        private long lastLevel = 0;

        @Override
        public void onBufferReceived(byte[] buffer) {}

        @Override
        public void onEndOfSpeech() {}

        @Override
        public void onError(int error) {
            // 已经听到一部分了，就把听到的当作结果
            if (!lastPartial.isEmpty() && (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || error == SpeechRecognizer.ERROR_CLIENT)) {
                resolveCurrent(lastPartial);
                return;
            }
            rejectCurrent("E" + error + " " + errName(error), errName(error));
        }

        @Override
        public void onResults(Bundle results) {
            String t = best(results);
            resolveCurrent(t.isEmpty() ? lastPartial : t);
        }

        @Override
        public void onPartialResults(Bundle partialResults) {
            String t = best(partialResults);
            if (!t.isEmpty()) {
                lastPartial = t;
                JSObject o = new JSObject();
                o.put("text", t);
                notifyListeners("partial", o);
            }
        }

        @Override
        public void onEvent(int eventType, Bundle params) {}
    }

    private static String best(Bundle b) {
        if (b == null) return "";
        ArrayList<String> m = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return m != null && !m.isEmpty() && m.get(0) != null ? m.get(0) : "";
    }

    private static String errName(int code) {
        switch (code) {
            case 1: // ERROR_NETWORK_TIMEOUT
            case 2: // ERROR_NETWORK
                return "network";
            case 3: // ERROR_AUDIO
                return "audio";
            case 5: // ERROR_CLIENT
                return "client";
            case 6: // ERROR_SPEECH_TIMEOUT
            case 7: // ERROR_NO_MATCH
                return "no-speech";
            case 8: // ERROR_RECOGNIZER_BUSY
            case 10: // ERROR_TOO_MANY_REQUESTS
                return "busy";
            case 9: // ERROR_INSUFFICIENT_PERMISSIONS
                return "not-allowed";
            case 12: // ERROR_LANGUAGE_NOT_SUPPORTED
            case 13: // ERROR_LANGUAGE_UNAVAILABLE
                return "language";
            default: // 4 SERVER, 11 SERVER_DISCONNECTED, 14, 15 ...
                return "server";
        }
    }

    private void resolveCurrent(String text) {
        if (current == null) return;
        JSObject r = new JSObject();
        r.put("text", text == null ? "" : text);
        PluginCall c = current;
        current = null;
        c.resolve(r);
    }

    private void rejectCurrent(String msg, String code) {
        if (current == null) return;
        PluginCall c = current;
        current = null;
        c.reject(msg, code);
    }

    private void destroyRecognizer() {
        if (recognizer != null) {
            try {
                recognizer.destroy();
            } catch (Exception ignored) {}
            recognizer = null;
        }
    }
}
