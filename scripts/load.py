"""Reads `jfr print` of a start and says which thread, package and method had the processor."""
import collections
import re
import sys

threads, own, under = collections.Counter(), collections.Counter(), collections.Counter()
total = 0
for event in sys.stdin.read().split("jdk.ExecutionSample {")[1:]:
    thread = re.search(r'sampledThread = "([^"]*)"', event)
    stack = re.findall(r"^\s+([\w.$<>/]+)\(", event.split("stackTrace = [")[-1], re.M)
    if not stack or not thread:
        continue
    total += 1
    name = re.sub(r"\d+", "#", thread[1])
    threads[name] += 1
    if name not in ("main", "Render thread"):
        continue
    own[stack[0]] += 1
    packages = {".".join(frame.split(".")[:3]) for frame in stack}
    under.update(packages)
for title, counts in (("Threads", threads), ("Main thread: method", own), ("Main thread: anywhere below", under)):
    print(f"\n{title} (of {total})")
    for name, count in counts.most_common(35):
        print(f"{count:6} {100 * count / total:5.1f}%  {name}")
