/* Synthetic FD fixture only. No networking, config, or real user data. */
#include <errno.h>
#include <fcntl.h>
#include <limits.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

int main(int argc, char **argv) {
    alarm(3);
    if (argc != 4 || strcmp(argv[1], "run") || strcmp(argv[2], "-c")) return 1;
    const char *a = getenv("XRAY_TUN_FD");
    const char *b = getenv("xray.tun.fd");
    if (!a || !b || strcmp(a, b)) return 2;
    char *end = NULL;
    errno = 0;
    long n = strtol(a, &end, 10);
    if (errno || end == a || *end || n < 0 || n > INT_MAX) return 3;
    int fd = (int)n;
    int flags = fcntl(fd, F_GETFD);
    if (flags < 0 || (flags & FD_CLOEXEC)) return 4;
    const char expected[] = "VITRUM_FD_TEST\n";
    char data[sizeof(expected) - 1];
    size_t used = 0;
    while (used < sizeof(data)) {
        ssize_t got = read(fd, data + used, sizeof(data) - used);
        if (got < 0 && errno == EINTR) continue;
        if (got <= 0) return 5;
        used += (size_t)got;
    }
    if (memcmp(data, expected, sizeof(data))) return 6;
    if (close(fd) != 0) return 7;
    puts("FD_PROBE_PASS");
    return 0;
}
