// Copyright (c) 2026 Retro-reing <retro@nextwired.com>
#include "AndroidCore.h"

#include <jni.h>
#include <string>

namespace {

std::string JStrToUtf8(JNIEnv* env, jstring s)
{
	if (!s) return "";
	const char* chars = env->GetStringUTFChars(s, nullptr);
	std::string out(chars ? chars : "");
	if (chars) env->ReleaseStringUTFChars(s, chars);
	return out;
}

} // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeInit(JNIEnv* env, jobject, jstring baseDir)
{
	return AndroidCore::Instance().Initialize(JStrToUtf8(env, baseDir)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeShutdown(JNIEnv*, jobject)
{
	AndroidCore::Instance().Shutdown();
}

JNIEXPORT void JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeReset(JNIEnv*, jobject)
{
	AndroidCore::Instance().Reset();
}

JNIEXPORT void JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeRescanRoms(JNIEnv*, jobject)
{
	AndroidCore::Instance().RescanRoms();
}

JNIEXPORT void JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeSetPaused(JNIEnv*, jobject, jboolean paused)
{
	AndroidCore::Instance().SetPaused(paused == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeSetSpeedMode(JNIEnv*, jobject, jint mode)
{
	AndroidCore::Instance().SetSpeedMode(static_cast<int>(mode));
}

JNIEXPORT jint JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeGetActualSpeedX100(JNIEnv*, jobject)
{
	return static_cast<jint>(AndroidCore::Instance().GetActualSpeedX100());
}

JNIEXPORT void JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeSetAudioDsp(JNIEnv*, jobject, jboolean warmLpf, jboolean mono)
{
	AndroidCore::Instance().SetAudioDspConfig(warmLpf == JNI_TRUE, mono == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeEnsureAudioRunning(JNIEnv*, jobject)
{
	AndroidCore::Instance().EnsureAudioRunning();
}

JNIEXPORT void JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeReopenAudioStream(JNIEnv*, jobject)
{
	AndroidCore::Instance().ReopenAudioStream();
}

JNIEXPORT void JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeApplyHardwareConfig(
	JNIEnv*, jobject, jint basicMode, jint clockMode, jint soundBoard, jboolean monitor15kHz)
{
	AndroidCore::Instance().ApplyHardwareConfig(
		static_cast<int>(basicMode),
		static_cast<int>(clockMode),
		static_cast<int>(soundBoard),
		monitor15kHz == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeSetMouseActive(JNIEnv*, jobject, jboolean active)
{
	AndroidCore::Instance().SetMouseActive(active == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeSetSoundBoardLive(JNIEnv*, jobject, jint soundBoard)
{
	AndroidCore::Instance().SetSoundBoardLive(static_cast<int>(soundBoard));
}

JNIEXPORT jboolean JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeMountFdd(
	JNIEnv* env, jobject, jint drive, jstring path, jint imageIndex, jboolean readOnly)
{
	return AndroidCore::Instance().MountFdd(
		static_cast<int>(drive),
		JStrToUtf8(env, path).c_str(),
		static_cast<int>(imageIndex),
		readOnly == JNI_TRUE) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeUnmountFdd(JNIEnv*, jobject, jint drive)
{
	AndroidCore::Instance().UnmountFdd(static_cast<int>(drive));
}

JNIEXPORT jint JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeGetDiskImageCount(JNIEnv*, jobject, jint drive)
{
	return static_cast<jint>(AndroidCore::Instance().GetDiskImageCount(static_cast<int>(drive)));
}

JNIEXPORT jstring JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeGetDiskImageName(JNIEnv* env, jobject, jint drive, jint imageIndex)
{
	const std::string name = AndroidCore::Instance().GetDiskImageName(static_cast<int>(drive), static_cast<int>(imageIndex));
	return env->NewStringUTF(name.c_str());
}

JNIEXPORT jint JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeGetCurrentDiskImage(JNIEnv*, jobject, jint drive)
{
	return static_cast<jint>(AndroidCore::Instance().GetCurrentDiskImage(static_cast<int>(drive)));
}

JNIEXPORT jboolean JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeSelectDiskImage(JNIEnv*, jobject, jint drive, jint imageIndex)
{
	return AndroidCore::Instance().SelectDiskImage(static_cast<int>(drive), static_cast<int>(imageIndex))
		? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeGetMountedFddPath(JNIEnv* env, jobject, jint drive)
{
	const std::string path = AndroidCore::Instance().GetMountedFddPath(static_cast<int>(drive));
	return env->NewStringUTF(path.c_str());
}

JNIEXPORT jboolean JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeMountTape(JNIEnv* env, jobject, jstring path)
{
	return AndroidCore::Instance().MountTape(JStrToUtf8(env, path).c_str()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeUnmountTape(JNIEnv*, jobject)
{
	AndroidCore::Instance().UnmountTape();
}

JNIEXPORT jboolean JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeRewindTape(JNIEnv*, jobject)
{
	return AndroidCore::Instance().RewindTape() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeGetMountedTapePath(JNIEnv* env, jobject)
{
	const std::string path = AndroidCore::Instance().GetMountedTapePath();
	return env->NewStringUTF(path.c_str());
}

JNIEXPORT jint JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeGetRhythmStatus(JNIEnv*, jobject)
{
	return static_cast<jint>(AndroidCore::Instance().GetRhythmStatus());
}

JNIEXPORT jboolean JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeSaveState(JNIEnv* env, jobject, jstring path)
{
	return AndroidCore::Instance().SaveState(JStrToUtf8(env, path).c_str()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeLoadState(JNIEnv* env, jobject, jstring path)
{
	return AndroidCore::Instance().LoadState(JStrToUtf8(env, path).c_str()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeSetUdFontData(
	JNIEnv* env, jobject,
	jbyteArray ank, jbyteArray kanji1, jbyteArray kanji2,
	jbyteArray ankMask, jbyteArray kanji1Mask, jbyteArray kanji2Mask)
{
	if (!ank || !kanji1 || !kanji2 || !ankMask || !kanji1Mask || !kanji2Mask)
		return;
	jbyte* pAnk = env->GetByteArrayElements(ank, nullptr);
	jbyte* pK1 = env->GetByteArrayElements(kanji1, nullptr);
	jbyte* pK2 = env->GetByteArrayElements(kanji2, nullptr);
	jbyte* pAM = env->GetByteArrayElements(ankMask, nullptr);
	jbyte* pK1M = env->GetByteArrayElements(kanji1Mask, nullptr);
	jbyte* pK2M = env->GetByteArrayElements(kanji2Mask, nullptr);

	AndroidCore::Instance().SetUdFontData(
		reinterpret_cast<const uint8_t*>(pAnk), static_cast<size_t>(env->GetArrayLength(ank)),
		reinterpret_cast<const uint8_t*>(pK1), static_cast<size_t>(env->GetArrayLength(kanji1)),
		reinterpret_cast<const uint8_t*>(pK2), static_cast<size_t>(env->GetArrayLength(kanji2)),
		reinterpret_cast<const uint8_t*>(pAM), static_cast<size_t>(env->GetArrayLength(ankMask)),
		reinterpret_cast<const uint8_t*>(pK1M), static_cast<size_t>(env->GetArrayLength(kanji1Mask)),
		reinterpret_cast<const uint8_t*>(pK2M), static_cast<size_t>(env->GetArrayLength(kanji2Mask)));

	env->ReleaseByteArrayElements(ank, pAnk, JNI_ABORT);
	env->ReleaseByteArrayElements(kanji1, pK1, JNI_ABORT);
	env->ReleaseByteArrayElements(kanji2, pK2, JNI_ABORT);
	env->ReleaseByteArrayElements(ankMask, pAM, JNI_ABORT);
	env->ReleaseByteArrayElements(kanji1Mask, pK1M, JNI_ABORT);
	env->ReleaseByteArrayElements(kanji2Mask, pK2M, JNI_ABORT);
}

JNIEXPORT void JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeSetFontSource(JNIEnv*, jobject, jint source)
{
	AndroidCore::Instance().SetFontSource(static_cast<int>(source));
}

JNIEXPORT void JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeSetKeyMatrix(JNIEnv*, jobject, jint port, jint bit, jboolean pressed)
{
	AndroidCore::Instance().EnqueueKeyMatrix(static_cast<int>(port), static_cast<int>(bit), pressed == JNI_TRUE);
}

JNIEXPORT jboolean JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeToggleLockKey(JNIEnv*, jobject, jint port, jint bit)
{
	return AndroidCore::Instance().ToggleLockKey(static_cast<int>(port), static_cast<int>(bit)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeSetJoyState(JNIEnv*, jobject, jint joyBits)
{
	AndroidCore::Instance().SetJoyState(static_cast<uint8_t>(joyBits & 0xFF));
}

JNIEXPORT void JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeAddMouseDelta(JNIEnv*, jobject, jint dx, jint dy)
{
	AndroidCore::Instance().AddMouseDelta(static_cast<int>(dx), static_cast<int>(dy));
}

JNIEXPORT void JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeSetMouseButtons(JNIEnv*, jobject, jint mask)
{
	AndroidCore::Instance().SetMouseButtons(static_cast<int>(mask));
}

JNIEXPORT jint JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeGetRomStatusMask(JNIEnv*, jobject)
{
	return static_cast<jint>(AndroidCore::Instance().GetRomStatusMask());
}

JNIEXPORT jint JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeGetStatusFlags(JNIEnv*, jobject)
{
	return static_cast<jint>(AndroidCore::Instance().GetStatusFlags());
}

JNIEXPORT void JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeSetShaderParams(
	JNIEnv*, jobject,
	jint filterId, jint aspectMode,
	jfloat scanlineStrength, jfloat vignetteStrength,
	jfloat aberrationPx, jfloat curvatureAmount,
	jfloat sharpness, jfloat maskStrength,
	jboolean smoothstepEnabled, jfloat scanlineNativeHeight)
{
	ShaderParams p;
	p.filterId = static_cast<int>(filterId);
	p.aspectMode = static_cast<int>(aspectMode);
	p.scanlineStrength = static_cast<float>(scanlineStrength);
	p.vignetteStrength = static_cast<float>(vignetteStrength);
	p.aberrationPx = static_cast<float>(aberrationPx);
	p.curvatureAmount = static_cast<float>(curvatureAmount);
	p.sharpness = static_cast<float>(sharpness);
	p.maskStrength = static_cast<float>(maskStrength);
	p.smoothstepEnabled = (smoothstepEnabled == JNI_TRUE);
	p.scanlineNativeHeight = static_cast<float>(scanlineNativeHeight);
	AndroidCore::Instance().SetShaderParams(p);
}

JNIEXPORT void JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeOnSurfaceCreated(JNIEnv*, jobject)
{
	AndroidCore::Instance().GetGLRenderer()->OnSurfaceCreated();
}

JNIEXPORT void JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeOnSurfaceChanged(JNIEnv*, jobject, jint w, jint h)
{
	AndroidCore::Instance().GetGLRenderer()->OnSurfaceChanged(static_cast<int>(w), static_cast<int>(h));
}

JNIEXPORT void JNICALL
Java_com_quasi88re_clean_Quasi88Native_nativeOnDrawFrame(JNIEnv*, jobject)
{
	auto* renderer = AndroidCore::Instance().GetGLRenderer();
	renderer->OnDrawFrame(AndroidCore::Instance().GetDrawDev());
}

} // extern "C"
