package app.exteraless.addons.api;

import java.io.IOException;

public interface VoskAddonApi {
    void init(String nativeLibDir);

    Object openModel(String modelDirPath) throws IOException;

    void closeModel(Object modelHandle);

    Object createRecognizer(Object modelHandle, float sampleRate) throws IOException;

    boolean acceptWaveForm(Object rec, short[] data, int len);

    String getResult(Object rec);

    String getFinalResult(Object rec);

    void closeRecognizer(Object rec);
}
