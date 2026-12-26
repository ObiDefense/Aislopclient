#pragma once
#include <windows.h>

// Shared between Aislopclient.exe (creates it) and aislopclient.dll (reports into it).
// Mapping name: Local\AislopclientStatus-<game pid>
struct InjectStatus {
    enum : LONG { Pending = 0, Ok = 1, Failed = 2 };
    volatile LONG state;
    wchar_t message[512];
};

inline void status_mapping_name(DWORD pid, wchar_t (&out)[64]) {
    wsprintfW(out, L"Local\\AislopclientStatus-%lu", pid);
}
