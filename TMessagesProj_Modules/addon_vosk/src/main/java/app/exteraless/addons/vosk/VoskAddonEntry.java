package app.exteraless.addons.vosk;

import org.vosk.LibVosk;
import org.vosk.LogLevel;
import org.vosk.Model;
import org.vosk.Recognizer;

import java.io.File;
import java.io.IOException;

import app.exteraless.addons.api.VoskAddonApi;

public final class VoskAddonEntry implements VoskAddonApi {

    private static volatile boolean initialized = false;

    public VoskAddonEntry() {
    }

    @Override
    public void init(String nativeLibDir) {
        if (initialized) {
            return;
        }
        synchronized (VoskAddonEntry.class) {
            if (initialized) {
                return;
            }
            if (nativeLibDir != null && !nativeLibDir.isEmpty()) {
                System.setProperty("jna.library.path", nativeLibDir);
                loadIfPresent(nativeLibDir, "libjnidispatch.so");
                loadIfPresent(nativeLibDir, "libvosk.so");
            }
            LibVosk.setLogLevel(LogLevel.WARNINGS);
            initialized = true;
        }
    }

    private static void loadIfPresent(String dir, String fileName) {
        File so = new File(dir, fileName);
        if (so.isFile()) {
            System.load(so.getAbsolutePath());
        }
    }

    @Override
    public Object openModel(String modelDirPath) throws IOException {
        return new Model(modelDirPath);
    }

    @Override
    public void closeModel(Object modelHandle) {
        if (modelHandle instanceof Model) {
            ((Model) modelHandle).close();
        }
    }

    @Override
    public Object createRecognizer(Object modelHandle, float sampleRate) throws IOException {
        if (!(modelHandle instanceof Model)) {
            throw new IOException("Invalid Vosk model handle");
        }
        return new Recognizer((Model) modelHandle, sampleRate);
    }

    @Override
    public boolean acceptWaveForm(Object rec, short[] data, int len) {
        if (!(rec instanceof Recognizer)) {
            return false;
        }
        return ((Recognizer) rec).acceptWaveForm(data, len);
    }

    @Override
    public String getResult(Object rec) {
        if (!(rec instanceof Recognizer)) {
            return "";
        }
        return ((Recognizer) rec).getResult();
    }

    @Override
    public String getFinalResult(Object rec) {
        if (!(rec instanceof Recognizer)) {
            return "";
        }
        return ((Recognizer) rec).getFinalResult();
    }

    @Override
    public void closeRecognizer(Object rec) {
        if (rec instanceof Recognizer) {
            ((Recognizer) rec).close();
        }
    }
}
