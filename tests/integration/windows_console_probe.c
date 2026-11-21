/* Independent Windows console-control probe; no renderer or Rust involved. */
#include <windows.h>
#include <stdio.h>
#include <string.h>

static volatile LONG received = 0;
static HANDLE delivered_event = NULL;
static HANDLE report = INVALID_HANDLE_VALUE;

static void record(const char *line) {
    DWORD written;
    if (report != INVALID_HANDLE_VALUE) WriteFile(report, line, (DWORD)strlen(line), &written, NULL);
}

static BOOL WINAPI ignore_break(DWORD kind) {
    if (kind == CTRL_BREAK_EVENT) record("parent handler called\n");
    return kind == CTRL_BREAK_EVENT;
}

static BOOL WINAPI handler(DWORD kind) {
    if (kind == CTRL_BREAK_EVENT) {
        record("child handler called\n");
        InterlockedExchange(&received, 1);
        if (delivered_event) SetEvent(delivered_event);
        return TRUE;
    }
    return FALSE;
}

int main(int argc, char **argv) {
    int is_child = argc == 2 && strcmp(argv[1], "child") == 0;
    char report_base[MAX_PATH], report_path[MAX_PATH + 8];
    if (GetEnvironmentVariableA("PICTSUMU_PROBE_LOG", report_base, MAX_PATH)) {
        snprintf(report_path, sizeof(report_path), "%s.%s", report_base, is_child ? "child" : "parent");
        report = CreateFileA(report_path, FILE_APPEND_DATA, FILE_SHARE_READ | FILE_SHARE_WRITE,
                             NULL, OPEN_ALWAYS, FILE_ATTRIBUTE_NORMAL, NULL);
    }
    if (is_child) {
        delivered_event = OpenEventA(EVENT_MODIFY_STATE, FALSE, "PicTsumuConsoleProbeDelivered");
        if (!delivered_event) return 13;
        if (!SetConsoleCtrlHandler(handler, TRUE)) return 10;
        HANDLE ready = OpenEventA(EVENT_MODIFY_STATE, FALSE, "PicTsumuConsoleProbeReady");
        if (!ready || !SetEvent(ready)) return 11;
        record("child ready\n");
        CloseHandle(ready);
        for (int i = 0; i < 500; ++i) {
            if (InterlockedCompareExchange(&received, 0, 0)) return 0;
            Sleep(10);
        }
        return 12;
    }
    int broadcast = argc == 2 && strcmp(argv[1], "broadcast") == 0;
    if (!broadcast && GetConsoleCP() == 0 && !AllocConsole()) {
        fprintf(stderr, "AllocConsole failed: %lu\n", (unsigned long)GetLastError());
        return 2;
    }
    HANDLE ready = CreateEventA(NULL, TRUE, FALSE, "PicTsumuConsoleProbeReady");
    HANDLE delivered = CreateEventA(NULL, TRUE, FALSE, "PicTsumuConsoleProbeDelivered");
    if (!ready || !delivered) return 3;
    char path[MAX_PATH], command[MAX_PATH + 16];
    if (!GetModuleFileNameA(NULL, path, MAX_PATH)) return 4;
    snprintf(command, sizeof(command), "\"%s\" child", path);
    STARTUPINFOA startup = {0};
    PROCESS_INFORMATION process = {0};
    startup.cb = sizeof(startup);
    if (!CreateProcessA(NULL, command, NULL, NULL, TRUE, broadcast ? CREATE_NEW_CONSOLE : CREATE_NEW_PROCESS_GROUP,
                        NULL, NULL, &startup, &process)) return 5;
    DWORD ready_status = WaitForSingleObject(ready, 10000);
    CloseHandle(ready);
    if (ready_status != WAIT_OBJECT_0) {
        TerminateProcess(process.hProcess, 20);
        fprintf(stderr, "child was not ready: %lu\n", (unsigned long)ready_status);
        return 6;
    }
    if (broadcast) {
        record("parent attaching child console\n");
        FreeConsole();
        if (!AttachConsole(process.dwProcessId) || !SetConsoleCtrlHandler(ignore_break, TRUE)) {
            record("parent attach or handler registration failed\n");
            TerminateProcess(process.hProcess, 22);
            return 8;
        }
    }
    record("parent sending event\n");
    BOOL sent = GenerateConsoleCtrlEvent(CTRL_BREAK_EVENT, broadcast ? 0 : process.dwProcessId);
    record("parent returned from send\n");
    DWORD sent_error = sent ? 0 : GetLastError();
    DWORD delivery = WaitForSingleObject(delivered, 6000);
    CloseHandle(delivered);
    DWORD wait = WaitForSingleObject(process.hProcess, 10000), code = 999;
    if (wait == WAIT_OBJECT_0) GetExitCodeProcess(process.hProcess, &code);
    else TerminateProcess(process.hProcess, 21);
    if (broadcast) {
        SetConsoleCtrlHandler(ignore_break, FALSE);
        FreeConsole();
        AttachConsole(ATTACH_PARENT_PROCESS);
    }
    CloseHandle(process.hThread);
    CloseHandle(process.hProcess);
    printf("mode=%s sent=%d error=%lu delivery=%lu wait=%lu child_exit=%lu\n", broadcast ? "broadcast" : "group", (int)sent,
           (unsigned long)sent_error, (unsigned long)delivery, (unsigned long)wait, (unsigned long)code);
    return sent && delivery == WAIT_OBJECT_0 && wait == WAIT_OBJECT_0 && code == 0 ? 0 : 7;
}
