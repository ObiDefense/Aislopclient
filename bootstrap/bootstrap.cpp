// aislopclient.dll - runs inside the game. Finds the JVM, loads client.jar next to the class
// loader that owns LWJGL, and hooks three GLFW functions so the Java side gets a per-frame call.
#include <windows.h>
#include <jni.h>
#include <jvmti.h>
#include <MinHook.h>

#include <atomic>
#include <cstring>
#include <stdexcept>
#include <string>

#include "status.h"

namespace {

constexpr int kGlfwCursor = 0x00033001;

HMODULE g_module = nullptr;
JavaVM* g_vm = nullptr;
jclass g_main = nullptr;
jmethodID g_on_frame = nullptr;
bool g_first_frame = true;   // render thread only
bool g_dead = false;         // render thread only

// While the ClickGUI is open the game must not move or grab the cursor. What it asked for is
// remembered here and applied by the Java side when the GUI closes.
std::atomic<bool> g_captured{false};
std::atomic<int> g_game_mode{0};
std::atomic<double> g_game_x{0}, g_game_y{0};

using SwapBuffersFn = void (*)(void*);
using SetInputModeFn = void (*)(void*, int, int);
using SetCursorPosFn = void (*)(void*, double, double);
SwapBuffersFn o_swap_buffers = nullptr;
SetInputModeFn o_set_input_mode = nullptr;
SetCursorPosFn o_set_cursor_pos = nullptr;

std::wstring widen(const std::string& s) {
    const int n = MultiByteToWideChar(CP_UTF8, 0, s.data(), static_cast<int>(s.size()), nullptr, 0);
    std::wstring out(n, L'\0');
    MultiByteToWideChar(CP_UTF8, 0, s.data(), static_cast<int>(s.size()), out.data(), n);
    return out;
}

void report(LONG state, const std::string& message) {
    wchar_t name[64];
    status_mapping_name(GetCurrentProcessId(), name);
    HANDLE mapping = OpenFileMappingW(FILE_MAP_WRITE, FALSE, name);
    if (!mapping) return;
    if (auto* s = static_cast<InjectStatus*>(MapViewOfFile(mapping, FILE_MAP_WRITE, 0, 0, sizeof(InjectStatus)))) {
        lstrcpynW(s->message, widen(message).c_str(), ARRAYSIZE(s->message));
        InterlockedExchange(&s->state, state);
        UnmapViewOfFile(s);
    }
    CloseHandle(mapping);
}

std::string to_string(JNIEnv* env, jstring s) {
    if (!s) return {};
    const char* chars = env->GetStringUTFChars(s, nullptr);
    if (!chars) return {};
    std::string out(chars);
    env->ReleaseStringUTFChars(s, chars);
    return out;
}

// Turns a pending Java exception into a C++ one.
void check(JNIEnv* env, const char* what) {
    jthrowable t = env->ExceptionOccurred();
    if (!t) return;
    env->ExceptionClear();
    std::string detail;
    jclass object = env->FindClass("java/lang/Object");
    jmethodID to_str = env->GetMethodID(object, "toString", "()Ljava/lang/String;");
    auto text = static_cast<jstring>(env->CallObjectMethod(t, to_str));
    if (env->ExceptionCheck()) env->ExceptionClear();
    else detail = to_string(env, text);
    throw std::runtime_error(std::string(what) + ": " + detail);
}

void hk_swap_buffers(void* window) {
    JNIEnv* env = nullptr;
    if (!g_dead && g_vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_8) == JNI_OK &&
        !env->ExceptionCheck() && env->PushLocalFrame(8) == 0) {
        auto error = static_cast<jstring>(
            env->CallStaticObjectMethod(g_main, g_on_frame, reinterpret_cast<jlong>(window)));
        std::string message;
        if (env->ExceptionCheck()) {
            env->ExceptionDescribe();
            env->ExceptionClear();
            message = "uncaught exception while drawing";
        } else {
            message = to_string(env, error);
        }
        env->PopLocalFrame(nullptr);
        if (!message.empty()) {
            g_dead = true;
            g_captured = false;
            report(InjectStatus::Failed, message + " (restart the game before trying again)");
        } else if (g_first_frame) {
            report(InjectStatus::Ok, "");
        }
        g_first_frame = false;
    }
    o_swap_buffers(window);
}

void hk_set_input_mode(void* window, int mode, int value) {
    if (mode == kGlfwCursor && g_captured) {
        g_game_mode = value;
        return;
    }
    o_set_input_mode(window, mode, value);
}

void hk_set_cursor_pos(void* window, double x, double y) {
    if (g_captured) {
        g_game_x = x;
        g_game_y = y;
        return;
    }
    o_set_cursor_pos(window, x, y);
}

void JNICALL native_capture(JNIEnv*, jclass, jint mode, jdouble x, jdouble y) {
    g_game_mode = mode;
    g_game_x = x;
    g_game_y = y;
    g_captured = true;
}
void JNICALL native_release(JNIEnv*, jclass) { g_captured = false; }
jint JNICALL native_mode(JNIEnv*, jclass) { return g_game_mode; }
jdouble JNICALL native_x(JNIEnv*, jclass) { return g_game_x; }
jdouble JNICALL native_y(JNIEnv*, jclass) { return g_game_y; }

JavaVM* find_vm() {
    HMODULE jvm = GetModuleHandleW(L"jvm.dll");
    if (!jvm) throw std::runtime_error("this process has no Java VM");
    using Fn = jint(JNICALL*)(JavaVM**, jsize, jsize*);
    auto get_vms = reinterpret_cast<Fn>(GetProcAddress(jvm, "JNI_GetCreatedJavaVMs"));
    JavaVM* vm = nullptr;
    jsize count = 0;
    if (!get_vms || get_vms(&vm, 1, &count) != JNI_OK || count < 1)
        throw std::runtime_error("the Java VM is not running yet");
    return vm;
}

// The loader that owns LWJGL is the one that can see the game: the system loader on vanilla,
// a mod loader's own one elsewhere. JVMTI is the only way to ask without knowing which.
jobject find_game_loader(JNIEnv* env) {
    jvmtiEnv* ti = nullptr;
    if (g_vm->GetEnv(reinterpret_cast<void**>(&ti), JVMTI_VERSION_1_2) != JNI_OK)
        throw std::runtime_error("JVMTI is not available");

    jint count = 0;
    jclass* classes = nullptr;
    jobject loader = nullptr;
    bool found = false;
    if (ti->GetLoadedClasses(&count, &classes) == JVMTI_ERROR_NONE) {
        for (jint i = 0; i < count; ++i) {
            char* signature = nullptr;
            if (!found && ti->GetClassSignature(classes[i], &signature, nullptr) == JVMTI_ERROR_NONE) {
                jint status = 0;
                if (std::strcmp(signature, "Lorg/lwjgl/glfw/GLFW;") == 0 &&
                    ti->GetClassStatus(classes[i], &status) == JVMTI_ERROR_NONE &&
                    (status & JVMTI_CLASS_STATUS_INITIALIZED)) {
                    found = ti->GetClassLoader(classes[i], &loader) == JVMTI_ERROR_NONE;
                }
                ti->Deallocate(reinterpret_cast<unsigned char*>(signature));
            }
            env->DeleteLocalRef(classes[i]);
        }
        ti->Deallocate(reinterpret_cast<unsigned char*>(classes));
    }
    ti->DisposeEnvironment();
    if (!found) throw std::runtime_error("LWJGL is not loaded yet - wait for the game window");
    return loader;
}

jobject open_client_jar(JNIEnv* env, jobject parent) {
    wchar_t path[MAX_PATH * 2];
    const DWORD length = GetModuleFileNameW(g_module, path, ARRAYSIZE(path));
    std::wstring jar(path, length);
    jar = jar.substr(0, jar.find_last_of(L'\\') + 1) + L"client.jar";

    jclass file_class = env->FindClass("java/io/File");
    jstring jpath = env->NewString(reinterpret_cast<const jchar*>(jar.c_str()), static_cast<jsize>(jar.size()));
    jobject file = env->NewObject(file_class, env->GetMethodID(file_class, "<init>", "(Ljava/lang/String;)V"), jpath);
    jobject uri = env->CallObjectMethod(file, env->GetMethodID(file_class, "toURI", "()Ljava/net/URI;"));
    check(env, "client.jar path");
    jclass uri_class = env->FindClass("java/net/URI");
    jobject url = env->CallObjectMethod(uri, env->GetMethodID(uri_class, "toURL", "()Ljava/net/URL;"));
    check(env, "client.jar url");
    jobjectArray urls = env->NewObjectArray(1, env->FindClass("java/net/URL"), url);
    jclass loader_class = env->FindClass("java/net/URLClassLoader");
    jobject loader = env->NewObject(
        loader_class,
        env->GetMethodID(loader_class, "<init>", "([Ljava/net/URL;Ljava/lang/ClassLoader;)V"),
        urls, parent);
    check(env, "opening client.jar");
    return loader;
}

jclass load_class(JNIEnv* env, jobject loader, const char* name) {
    jclass loader_class = env->FindClass("java/lang/ClassLoader");
    jmethodID load = env->GetMethodID(loader_class, "loadClass", "(Ljava/lang/String;)Ljava/lang/Class;");
    auto cls = static_cast<jclass>(env->CallObjectMethod(loader, load, env->NewStringUTF(name)));
    check(env, name);
    return cls;
}

template <class Fn>
void hook(JNIEnv* env, jmethodID address_of, const char* name, Fn detour, Fn* original) {
    const jlong address = env->CallStaticLongMethod(g_main, address_of, env->NewStringUTF(name));
    check(env, name);
    if (address == 0 || MH_CreateHook(reinterpret_cast<void*>(address), reinterpret_cast<void*>(detour),
                                      reinterpret_cast<void**>(original)) != MH_OK)
        throw std::runtime_error(std::string("could not hook ") + name);
}

void start(JNIEnv* env) {
    jobject loader = open_client_jar(env, find_game_loader(env));
    g_main = static_cast<jclass>(env->NewGlobalRef(load_class(env, loader, "aislop.client.Main")));
    jclass natives = load_class(env, loader, "aislop.client.Native");

    JNINativeMethod methods[] = {
        {const_cast<char*>("capture"), const_cast<char*>("(IDD)V"), reinterpret_cast<void*>(native_capture)},
        {const_cast<char*>("release"), const_cast<char*>("()V"), reinterpret_cast<void*>(native_release)},
        {const_cast<char*>("gameCursorMode"), const_cast<char*>("()I"), reinterpret_cast<void*>(native_mode)},
        {const_cast<char*>("gameCursorX"), const_cast<char*>("()D"), reinterpret_cast<void*>(native_x)},
        {const_cast<char*>("gameCursorY"), const_cast<char*>("()D"), reinterpret_cast<void*>(native_y)},
    };
    env->RegisterNatives(natives, methods, ARRAYSIZE(methods));
    check(env, "registering natives");

    g_on_frame = env->GetStaticMethodID(g_main, "onFrame", "(J)Ljava/lang/String;");
    check(env, "Main.onFrame");
    jmethodID address_of = env->GetStaticMethodID(g_main, "glfwAddress", "(Ljava/lang/String;)J");
    check(env, "Main.glfwAddress");

    if (MH_Initialize() != MH_OK) throw std::runtime_error("could not initialise MinHook");
    try {
        hook(env, address_of, "glfwSwapBuffers", hk_swap_buffers, &o_swap_buffers);
        hook(env, address_of, "glfwSetInputMode", hk_set_input_mode, &o_set_input_mode);
        hook(env, address_of, "glfwSetCursorPos", hk_set_cursor_pos, &o_set_cursor_pos);
        if (MH_EnableHook(MH_ALL_HOOKS) != MH_OK) throw std::runtime_error("could not enable hooks");
    } catch (...) {
        MH_Uninitialize();
        throw;
    }
}

DWORD WINAPI worker(LPVOID) {
    bool ok = false;
    try {
        g_vm = find_vm();
        JNIEnv* env = nullptr;
        if (g_vm->AttachCurrentThreadAsDaemon(reinterpret_cast<void**>(&env), nullptr) != JNI_OK)
            throw std::runtime_error("could not attach to the Java VM");
        try {
            start(env);
            ok = true;
        } catch (const std::exception& e) {
            report(InjectStatus::Failed, e.what());
        }
        g_vm->DetachCurrentThread();
    } catch (const std::exception& e) {
        report(InjectStatus::Failed, e.what());
    }
    // Nothing is hooked after a failed start, so unload and let the user simply try again.
    if (!ok) FreeLibraryAndExitThread(g_module, 1);
    return 0;
}

} // namespace

BOOL APIENTRY DllMain(HINSTANCE instance, DWORD reason, LPVOID) {
    if (reason == DLL_PROCESS_ATTACH) {
        g_module = instance;
        DisableThreadLibraryCalls(instance);
        if (HANDLE thread = CreateThread(nullptr, 0, worker, nullptr, 0, nullptr)) CloseHandle(thread);
    }
    return TRUE;
}
