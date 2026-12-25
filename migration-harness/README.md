# Migration Harness

Small C++ programs ("probes") run the pinned QuantLib and write what it returns to JSON files. The Java tests compare the
port with those files, so every expected value comes from C++.

## Structure

- `cpp/quantlib/`: git submodule. Its commit is the QuantLib version the port follows. Do not modify it.
- `cpp/probes/`: C++17 programs. Every `*_probe.cpp` is found and built automatically.
- `cpp/third_party/nlohmann/json.hpp`: JSON library, one header.
- `cpp/CMakeLists.txt`: builds QuantLib and the probes, without fused multiply-add, because Java rounds twice there.
- `references/`: the JSON files, committed.

Needs Boost (`brew install boost`), CMake 3.18 or later, a C++17 compiler and Python 3.

## Commands

- `./setup.sh`: check out the pinned QuantLib and build it with all probes. `JOBS=4 ./setup.sh` uses 4 threads.
- `./regenerate.py`: run every probe three times and compare with the committed references. Fails if a number moved, a probe
  does not build, fails or gives different output from run to run, or if no probe writes a reference.
- `./regenerate.py heston`: the same for the probes with `heston` in their name.
- `./regenerate.py --write`: also replace the references that changed. Explain every number that moves in the commit.

## Moving to another QuantLib version

Check out the new commit in `cpp/quantlib`, run `./setup.sh`, then `./regenerate.py` to see what moved before using `--write`.
