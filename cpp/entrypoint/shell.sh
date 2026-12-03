# C++ subproject dev-shell setup. Source the emsdk env (when present) so emcc/em++/
# emcmake are on PATH for `make webassembly`; a lean image without emsdk simply skips it.
set -e
[ -f /opt/emsdk/emsdk_env.sh ] && . /opt/emsdk/emsdk_env.sh >/dev/null 2>&1 || true
cd /hanoi-cpp

# clangd reads build/compile_commands.json (named by the repo's .clangd). CMake
# records absolute paths and refuses a build dir configured for another source
# path, so a build dir configured outside this container gives clangd paths that
# do not exist here. Configure one for /hanoi-cpp when it is missing or was set
# up elsewhere; configuring writes compile_commands.json without compiling.
build_source=$(sed -n 's/^CMAKE_HOME_DIRECTORY:INTERNAL=//p' \
    build/CMakeCache.txt 2>/dev/null || true)
if [ "$build_source" != "/hanoi-cpp" ]; then
    if [ -n "$build_source" ]; then
        echo "shell.sh: build was configured for $build_source;" \
            "reconfiguring it for /hanoi-cpp" >&2
        rm -rf build
    fi
    cmake -S . -B build -G Ninja -DCMAKE_EXPORT_COMPILE_COMMANDS=ON >/dev/null ||
        echo "shell.sh: cmake configure failed; clangd has no compile database" >&2
fi
# No args -> interactive shell. Args (a `-c '...'` payload from `make shell-exec`) -> run
# them after setup, in a fresh bash not under -e.
exec bash "$@"
