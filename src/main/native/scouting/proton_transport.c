/* Proton transport only. FM routines run exclusively through the existing
 * one-shot window callback. All executable allocations remain pinned until FM exits. */
#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <tlhelp32.h>
#include <stdint.h>
#include <stdio.h>
#include <fcntl.h>
#include <io.h>

typedef uint64_t U;
static HANDLE process;
static DWORD pid;
static U code, control, install_offset, uninstall_offset;
static int poisoned;

static int input(void *data, size_t size) { return fread(data, 1, size, stdin) == size; }
static int output(const void *data, size_t size) {
    return fwrite(data, 1, size, stdout) == size && fflush(stdout) == 0;
}
static int response(U status) {
    U result[2] = {status, status ? GetLastError() : 0};
    return output(result, sizeof result);
}
static int read_state(U *state) {
    SIZE_T count = 0;
    return ReadProcessMemory(process, (void *)(uintptr_t)control, state, 85 * 8, &count) && count == 85 * 8;
}
static int write_remote(U address, const void *bytes, size_t size) {
    SIZE_T count = 0;
    return WriteProcessMemory(process, (void *)(uintptr_t)address, bytes, size, &count) && count == size;
}
static int remote(U offset) {
    HANDLE thread = CreateRemoteThread(process, NULL, 0,
        (LPTHREAD_START_ROUTINE)(uintptr_t)(code + offset), (void *)(uintptr_t)control, 0, NULL);
    DWORD result = 0;
    if (!thread) return 0;
    if (WaitForSingleObject(thread, 5000) != WAIT_OBJECT_0) poisoned = 1;
    else if (!GetExitCodeThread(thread, &result)) poisoned = 1;
    CloseHandle(thread);
    return !poisoned && result == 1;
}
static U module(DWORD owner, const wchar_t *name, DWORD *size) {
    HANDLE snapshot = CreateToolhelp32Snapshot(TH32CS_SNAPMODULE | TH32CS_SNAPMODULE32, owner);
    if (snapshot == INVALID_HANDLE_VALUE) return 0;
    MODULEENTRY32W entry = {0}; entry.dwSize = sizeof entry;
    U found = 0;
    if (Module32FirstW(snapshot, &entry)) do {
        if (!_wcsicmp(entry.szModule, name)) {
            found = (U)(uintptr_t)entry.modBaseAddr;
            if (size) *size = entry.modBaseSize;
            break;
        }
    } while (Module32NextW(snapshot, &entry));
    CloseHandle(snapshot);
    return found;
}
static DWORD find_fm(void) {
    HANDLE snapshot = CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0);
    if (snapshot == INVALID_HANDLE_VALUE) return 0;
    PROCESSENTRY32W entry = {0}; entry.dwSize = sizeof entry;
    DWORD found = 0;
    if (Process32FirstW(snapshot, &entry)) do {
        if (!_wcsicmp(entry.szExeFile, L"fm.exe")) {
            if (found) { found = 0; break; } /* Never choose between saves. */
            found = entry.th32ProcessID;
        }
    } while (Process32NextW(snapshot, &entry));
    CloseHandle(snapshot);
    return found;
}
static U api(const wchar_t *library, const char *name) {
    HMODULE local = LoadLibraryW(library), owner = NULL;
    FARPROC function = local ? GetProcAddress(local, name) : NULL;
    if (!function || !GetModuleHandleExW(GET_MODULE_HANDLE_EX_FLAG_FROM_ADDRESS |
            GET_MODULE_HANDLE_EX_FLAG_UNCHANGED_REFCOUNT, (LPCWSTR)function, &owner)) return 0;
    wchar_t path[1024];
    DWORD length = GetModuleFileNameW(owner, path, 1024);
    if (!length || length >= 1024) return 0;
    const wchar_t *basename = wcsrchr(path, L'\\');
    DWORD size = 0;
    U base = module(pid, basename ? basename + 1 : path, &size);
    U offset = (U)(uintptr_t)function - (U)(uintptr_t)owner;
    return base && offset < size ? base + offset : 0;
}
static BOOL CALLBACK window_callback(HWND window, LPARAM data) {
    DWORD owner = 0;
    GetWindowThreadProcessId(window, &owner);
    if (owner == pid && IsWindowVisible(window)) {
        *(HWND *)data = window;
        return FALSE;
    }
    return TRUE;
}
static int send(HWND window, UINT message, U wp, U lp) {
    DWORD_PTR result = 0;
    return SendMessageTimeoutW(window, message, (WPARAM)wp, (LPARAM)lp,
            SMTO_ABORTIFHUNG, 5000, &result) != 0;
}
static U execute(U *state, const U *apis) {
    HWND window = NULL;
    EnumWindows(window_callback, (LPARAM)&window);
    DWORD owner = 0, thread = window ? GetWindowThreadProcessId(window, &owner) : 0;
    if (!thread || owner != pid) return 10;
    U previous[85];
    if (!read_state(previous)) return 11;
    if (previous[56] || !send(window, 0, 0, 0) || !read_state(previous) || previous[56]) return 12;
    state[1] = (U)(uintptr_t)window;
    for (int i = 0; i < 4; ++i) state[2 + i] = apis[i];
    state[6] = thread;
    /* Host supplies a cryptographically random per-dispatch cookie in slot 7. */
    state[8] = 0x8351;
    if (!write_remote(control, state, 85 * 8)) return 13;
    if (!remote(install_offset)) {
        if (!poisoned && !remote(uninstall_offset)) poisoned = 1;
        return 14;
    }
    if (!send(window, 0x8351, state[7], control) || !read_state(state) || state[9] < 2) {
        poisoned = 1;
        return 15;
    }
    if (state[54] != 1 || !remote(uninstall_offset)) { poisoned = 1; return 16; }
    return state[9] == 2 ? 0 : 17;
}
int main(void) {
    _setmode(_fileno(stdin), _O_BINARY);
    _setmode(_fileno(stdout), _O_BINARY);
    U init[4];
    if (!input(init, sizeof init)) return 1;
    if (init[1] < 100 || init[1] > 16384 || init[2] >= init[1] || init[3] >= init[1]) {
        response(1); return 1;
    }
    pid = find_fm();
    U base = pid ? module(pid, L"game_plugin.dll", NULL) : 0;
    if (!base || base != init[0]) { response(2); return 1; }
    process = OpenProcess(0x10043A, FALSE, pid);
    if (!process) { response(3); return 1; }
    U apis[4] = {api(L"user32.dll", "GetWindowLongPtrW"), api(L"user32.dll", "SetWindowLongPtrW"),
        api(L"user32.dll", "CallWindowProcW"), api(L"kernel32.dll", "GetCurrentThreadId")};
    for (int i = 0; i < 4; ++i) if (!apis[i]) { response(4); CloseHandle(process); return 1; }
    code = (U)(uintptr_t)VirtualAllocEx(process, NULL, (SIZE_T)init[1], MEM_COMMIT | MEM_RESERVE, PAGE_READWRITE);
    control = (U)(uintptr_t)VirtualAllocEx(process, NULL, 4096, MEM_COMMIT | MEM_RESERVE, PAGE_READWRITE);
    unsigned char image[16384];
    U addresses[3] = {base, code, control};
    if (!code || !control) { response(5); goto setup_failure; }
    if (!response(0) || !output(addresses, sizeof addresses) || !input(image, (size_t)init[1])) goto setup_failure;
    DWORD old;
    if (!write_remote(code, image, (size_t)init[1]) ||
            !VirtualProtectEx(process, (void *)(uintptr_t)code, (SIZE_T)init[1], PAGE_EXECUTE_READ, &old) ||
            !FlushInstructionCache(process, (void *)(uintptr_t)code, (SIZE_T)init[1])) {
        response(6); goto setup_failure;
    }
    install_offset = init[2]; uninstall_offset = init[3];
    if (response(0)) {
        U state[85];
        while (input(state, sizeof state)) {
            if (state[10] != base) { response(7); break; }
            U status = execute(state, apis);
            if (!response(status)) break;
            /* These failures precede installation; the next request can retry safely. */
            if (status >= 10 && status <= 13) continue;
            if (status || !output(state, sizeof state)) break;
        }
    }
    /* Even a forwarded callback may still have a return address in the code.
     * Never free either allocation after making the first callback possible. */
    CloseHandle(process);
    return poisoned ? 2 : 0;
setup_failure:
    if (code) VirtualFreeEx(process, (void *)(uintptr_t)code, 0, MEM_RELEASE);
    if (control) VirtualFreeEx(process, (void *)(uintptr_t)control, 0, MEM_RELEASE);
    CloseHandle(process);
    return 1;
}
