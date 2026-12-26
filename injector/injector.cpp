// Aislopclient.exe - waits for a Minecraft 1.21.11 window, unpacks the DLL and jar it carries,
// and loads the DLL into the game.  Usage: Aislopclient.exe [pid]
#include <windows.h>
#include <tlhelp32.h>
#include <conio.h>

#include <cstdio>
#include <stdexcept>
#include <string>
#include <vector>

#include "../bootstrap/status.h"

namespace {

constexpr wchar_t kVersion[] = L"1.21.11";
constexpr wchar_t kDllName[] = L"aislopclient.dll";
constexpr wchar_t kJarName[] = L"client.jar";

struct Game {
    DWORD pid;
    std::wstring title;
};

struct Error : std::runtime_error {
    explicit Error(const std::string& what, DWORD code = 0)
        : std::runtime_error(code ? what + " (Windows error " + std::to_string(code) + ")" : what) {}
};

struct Handle {
    HANDLE h;
    explicit Handle(HANDLE handle) : h(handle) {}
    ~Handle() { if (h && h != INVALID_HANDLE_VALUE) CloseHandle(h); }
    Handle(const Handle&) = delete;
    Handle& operator=(const Handle&) = delete;
    explicit operator bool() const { return h && h != INVALID_HANDLE_VALUE; }
};

BOOL CALLBACK collect_window(HWND hwnd, LPARAM out) {
    wchar_t cls[32]{}, title[256]{};
    GetClassNameW(hwnd, cls, ARRAYSIZE(cls));
    GetWindowTextW(hwnd, title, ARRAYSIZE(title));
    if (IsWindowVisible(hwnd) && wcscmp(cls, L"GLFW30") == 0 && wcsstr(title, kVersion)) {
        Game game{0, title};
        GetWindowThreadProcessId(hwnd, &game.pid);
        reinterpret_cast<std::vector<Game>*>(out)->push_back(game);
    }
    return TRUE;
}

std::vector<Game> find_games() {
    std::vector<Game> games;
    EnumWindows(collect_window, reinterpret_cast<LPARAM>(&games));
    return games;
}

bool interactive() {
    DWORD mode;
    return GetConsoleMode(GetStdHandle(STD_INPUT_HANDLE), &mode) != 0;
}

// wanted_pid is 0 unless one was given on the command line.
Game choose_game(DWORD wanted_pid) {
    std::vector<Game> games = find_games();
    if (wanted_pid) {
        for (const Game& game : games)
            if (game.pid == wanted_pid) return game;
        throw Error("that process has no Minecraft 1.21.11 window");
    }
    if (games.empty()) wprintf(L"Waiting for Minecraft %s... (start the game now)\n", kVersion);
    while (games.empty()) {
        Sleep(500);
        games = find_games();
    }
    if (games.size() == 1) return games[0];

    wprintf(L"More than one game is running:\n");
    const size_t shown = games.size() < 9 ? games.size() : 9;
    for (size_t i = 0; i < shown; ++i)
        wprintf(L"  %zu) %s  (pid %lu)\n", i + 1, games[i].title.c_str(), games[i].pid);
    if (!interactive()) throw Error("pass the pid of the one to use as an argument");
    wprintf(L"Press the number of the one to use.\n");
    for (;;) {
        const int key = _getch() - '1';
        if (key >= 0 && static_cast<size_t>(key) < shown) return games[key];
    }
}

bool already_loaded(DWORD pid) {
    // The call fails this way when the module list changes under it, and asks to be retried.
    HANDLE taken;
    do taken = CreateToolhelp32Snapshot(TH32CS_SNAPMODULE, pid);
    while (taken == INVALID_HANDLE_VALUE && GetLastError() == ERROR_BAD_LENGTH);
    Handle snapshot(taken);
    if (!snapshot) return false;
    MODULEENTRY32W module{sizeof(module)};
    for (BOOL more = Module32FirstW(snapshot.h, &module); more; more = Module32NextW(snapshot.h, &module))
        if (_wcsicmp(module.szModule, kDllName) == 0) return true;
    return false;
}

void write_resource(int id, const std::wstring& path) {
    HRSRC info = FindResourceW(nullptr, MAKEINTRESOURCEW(id), RT_RCDATA);
    HGLOBAL data = info ? LoadResource(nullptr, info) : nullptr;
    if (!data) throw Error("this exe is incomplete, rebuild it");
    const DWORD size = SizeofResource(nullptr, info);
    Handle file(CreateFileW(path.c_str(), GENERIC_WRITE, 0, nullptr, CREATE_ALWAYS, FILE_ATTRIBUTE_NORMAL, nullptr));
    DWORD written = 0;
    if (!file || !WriteFile(file.h, LockResource(data), size, &written, nullptr) || written != size)
        throw Error("could not unpack files to the temp folder", GetLastError());
}

// Each run unpacks to its own folder, because a running game keeps its copy locked.
std::wstring unpack(DWORD pid) {
    wchar_t temp[MAX_PATH + 1];
    if (!GetTempPathW(ARRAYSIZE(temp), temp)) throw Error("no temp folder", GetLastError());
    const std::wstring root = std::wstring(temp) + L"Aislopclient\\";
    CreateDirectoryW(root.c_str(), nullptr);

    // Drop leftovers from games that have since closed; a DLL still in use refuses deletion.
    WIN32_FIND_DATAW entry;
    HANDLE find = FindFirstFileW((root + L"run-*").c_str(), &entry);
    if (find != INVALID_HANDLE_VALUE) {
        do {
            const std::wstring old = root + entry.cFileName + L"\\";
            if (DeleteFileW((old + kDllName).c_str()) || GetLastError() == ERROR_FILE_NOT_FOUND) {
                DeleteFileW((old + kJarName).c_str());
                RemoveDirectoryW(old.c_str());
            }
        } while (FindNextFileW(find, &entry));
        FindClose(find);
    }

    const std::wstring dir = root + L"run-" + std::to_wstring(pid) + L"-" + std::to_wstring(GetTickCount64()) + L"\\";
    if (!CreateDirectoryW(dir.c_str(), nullptr)) throw Error("could not create a temp folder", GetLastError());
    write_resource(101, dir + kDllName);
    write_resource(102, dir + kJarName);
    return dir + kDllName;
}

void load_dll(HANDLE process, const std::wstring& dll) {
    const SIZE_T bytes = (dll.size() + 1) * sizeof(wchar_t);
    void* remote = VirtualAllocEx(process, nullptr, bytes, MEM_COMMIT | MEM_RESERVE, PAGE_READWRITE);
    if (!remote) throw Error("could not allocate memory in the game", GetLastError());
    if (!WriteProcessMemory(process, remote, dll.c_str(), bytes, nullptr))
        throw Error("could not write to the game", GetLastError());

    // kernel32 sits at the same address in every process of a boot session.
    auto load = reinterpret_cast<LPTHREAD_START_ROUTINE>(
        GetProcAddress(GetModuleHandleW(L"kernel32.dll"), "LoadLibraryW"));
    Handle thread(CreateRemoteThread(process, nullptr, 0, load, remote, 0, nullptr));
    if (!thread) throw Error("could not start a thread in the game", GetLastError());
    if (WaitForSingleObject(thread.h, 15000) != WAIT_OBJECT_0)
        throw Error("the game did not respond");   // the path may still be in use, so it is not freed
    DWORD result = 0;
    GetExitCodeThread(thread.h, &result);
    VirtualFreeEx(process, remote, 0, MEM_RELEASE);
    if (!result) throw Error("the game refused to load the DLL (antivirus may have blocked or removed it)");
}

void run(DWORD wanted_pid) {
    const Game game = choose_game(wanted_pid);
    wprintf(L"Found: %s (pid %lu)\n", game.title.c_str(), game.pid);
    if (already_loaded(game.pid)) throw Error("Aislopclient is already loaded in this game - press Right Shift");

    Handle process(OpenProcess(PROCESS_CREATE_THREAD | PROCESS_QUERY_INFORMATION | PROCESS_VM_OPERATION |
                                   PROCESS_VM_READ | PROCESS_VM_WRITE | SYNCHRONIZE,
                               FALSE, game.pid));
    if (!process) {
        const DWORD code = GetLastError();
        throw Error(code == ERROR_ACCESS_DENIED
                        ? "access denied - if the game runs as administrator, run this as administrator too"
                        : "could not open the game", code);
    }

    wchar_t name[64];
    status_mapping_name(game.pid, name);
    Handle mapping(CreateFileMappingW(INVALID_HANDLE_VALUE, nullptr, PAGE_READWRITE, 0, sizeof(InjectStatus), name));
    auto* status = mapping ? static_cast<InjectStatus*>(MapViewOfFile(mapping.h, FILE_MAP_ALL_ACCESS, 0, 0, sizeof(InjectStatus))) : nullptr;
    if (!status) throw Error("could not create the status block", GetLastError());

    wprintf(L"Injecting...\n");
    load_dll(process.h, unpack(game.pid));

    for (int i = 0; i < 200 && status->state == InjectStatus::Pending; ++i) {
        if (WaitForSingleObject(process.h, 100) == WAIT_OBJECT_0) throw Error("the game closed while loading");
    }
    if (status->state == InjectStatus::Pending)
        throw Error("no answer from the game after 20 seconds - is it frozen or minimised?");
    if (status->state == InjectStatus::Failed) {
        wprintf(L"%s\n", status->message);
        throw Error("the client could not start");
    }
}

} // namespace

int wmain(int argc, wchar_t** argv) {
    setvbuf(stdout, nullptr, _IONBF, 0);
    SetConsoleTitleW(L"Aislopclient");
    try {
        run(argc > 1 ? wcstoul(argv[1], nullptr, 10) : 0);
        wprintf(L"\nLoaded. Press Right Shift in the game to open the ClickGUI.\n");
        Sleep(4000);
        return 0;
    } catch (const std::exception& e) {
        printf("\nFailed: %s\n", e.what());
        if (interactive()) {
            printf("Press any key to close.\n");
            _getch();
        }
        return 1;
    }
}
