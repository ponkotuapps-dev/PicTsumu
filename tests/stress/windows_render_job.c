/* Start the renderer under a process commit limit and record its final counters. */
#include <windows.h>
#include <psapi.h>
#include <stdio.h>
#include <stdlib.h>
#include <wchar.h>

static void report_error(const char *operation, DWORD error) {
    fprintf(stderr, "%s failed: Windows error %lu\n", operation, (unsigned long)error);
}

int wmain(int argc, wchar_t **argv) {
    if (argc != 5) {
        fprintf(stderr, "usage: windows_render_job RENDERER REQUEST COMMIT_LIMIT_MIB COUNTERS_JSON\n");
        return 2;
    }
    wchar_t *end = NULL;
    unsigned long long mib = wcstoull(argv[3], &end, 10);
    const SIZE_T bytes_per_mib = 1024 * 1024;
    if (!mib || !end || *end || mib > (SIZE_T)-1 / bytes_per_mib) return 2;
    size_t command_length = wcslen(argv[1]) + wcslen(argv[2]) + 14;
    wchar_t *command = malloc(command_length * sizeof(*command));
    if (!command) return 1;
    swprintf(command, command_length, L"\"%ls\" render \"%ls\"", argv[1], argv[2]);

    int result = 1;
    HANDLE job = CreateJobObjectW(NULL, NULL);
    PROCESS_INFORMATION child = {0};
    JOBOBJECT_EXTENDED_LIMIT_INFORMATION limits = {0};
    limits.BasicLimitInformation.LimitFlags = JOB_OBJECT_LIMIT_PROCESS_MEMORY | JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE;
    limits.ProcessMemoryLimit = (SIZE_T)mib * bytes_per_mib;
    if (!job || !SetInformationJobObject(job, JobObjectExtendedLimitInformation, &limits, sizeof(limits))) {
        report_error("configure commit limit", GetLastError());
        goto done;
    }
    STARTUPINFOW startup = {0};
    startup.cb = sizeof(startup);
    startup.dwFlags = STARTF_USESTDHANDLES;
    startup.hStdInput = GetStdHandle(STD_INPUT_HANDLE);
    startup.hStdOutput = GetStdHandle(STD_OUTPUT_HANDLE);
    startup.hStdError = GetStdHandle(STD_ERROR_HANDLE);
    if (!CreateProcessW(argv[1], command, NULL, NULL, TRUE, CREATE_SUSPENDED, NULL, NULL, &startup, &child)) {
        report_error("start renderer suspended", GetLastError());
        goto done;
    }
    if (!AssignProcessToJobObject(job, child.hProcess)) {
        report_error("assign renderer to job", GetLastError());
        TerminateProcess(child.hProcess, 1);
        WaitForSingleObject(child.hProcess, INFINITE);
        goto done;
    }
    FILETIME created, exited, kernel, user;
    if (GetProcessTimes(child.hProcess, &created, &exited, &kernel, &user)) {
        ULARGE_INTEGER started;
        started.LowPart = created.dwLowDateTime;
        started.HighPart = created.dwHighDateTime;
        fprintf(stderr, "renderer PID=%lu creation FILETIME=%llu\n",
                (unsigned long)child.dwProcessId, (unsigned long long)started.QuadPart);
    } else {
        DWORD error = GetLastError();
        fprintf(stderr, "renderer PID=%lu\n", (unsigned long)child.dwProcessId);
        report_error("read renderer creation time", error);
    }
    fflush(stderr);
    if (ResumeThread(child.hThread) == (DWORD)-1) {
        report_error("resume renderer", GetLastError());
        goto done;
    }
    DWORD status;
    if (WaitForSingleObject(child.hProcess, INFINITE) != WAIT_OBJECT_0 || !GetExitCodeProcess(child.hProcess, &status)) {
        report_error("wait for renderer", GetLastError());
        goto done;
    }
    if (status != 0) {
        fprintf(stderr, "renderer exited with status 0x%08lx\n", (unsigned long)status);
    }
    PROCESS_MEMORY_COUNTERS_EX memory = {0};
    IO_COUNTERS io = {0};
    if (!GetProcessMemoryInfo(child.hProcess, (PROCESS_MEMORY_COUNTERS *)&memory, sizeof(memory)) ||
        !GetProcessIoCounters(child.hProcess, &io)) {
        report_error("read renderer counters", GetLastError());
        goto done;
    }
    FILE *report = _wfopen(argv[4], L"w");
    if (!report) { perror("open renderer counters"); goto done; }
    int count = fprintf(report,
        "{\"peak_working_set_bytes\":%llu,\"peak_commit_bytes\":%llu,"
        "\"read_transfer_bytes\":%llu,\"write_transfer_bytes\":%llu}\n",
        (unsigned long long)memory.PeakWorkingSetSize, (unsigned long long)memory.PeakPagefileUsage,
        (unsigned long long)io.ReadTransferCount, (unsigned long long)io.WriteTransferCount);
    if (fclose(report) || count < 0) goto done;
    result = status == 0 ? 0 : 1;
done:
    if (child.hThread) CloseHandle(child.hThread);
    if (child.hProcess) CloseHandle(child.hProcess);
    if (job) CloseHandle(job);
    free(command);
    return result;
}
