package com.aether.files.privileged;

interface IShizukuShellService {
    void destroy() = 16777114;
    String exec(String command, String cwd) = 1;
    int getUid() = 2;
    void interrupt() = 3;
}
