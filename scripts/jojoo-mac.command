#!/bin/bash
# Launch only the local jojooTV Android TV AVD. Never choose a physical device.
set -euo pipefail
cd "$(dirname "$0")/.."
export ANDROID_HOME="${JOJOO_SDK:-$HOME/.cache/jojoo-sdk}"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export PATH="$ANDROID_HOME/platform-tools:/opt/homebrew/bin:/usr/local/bin:$PATH"
export ANDROID_SERIAL=emulator-5562
export PYTHONDONTWRITEBYTECODE=1
python="$ANDROID_HOME/py/bin/python"
headless=false
fault=false
mirror=false
for arg in "$@"; do
    case "$arg" in
        --headless) headless=true ;;
        --fault) fault=true ;;
        --mirror) mirror=true ;;
        *) echo "用法  jojoo-mac.command [--headless] [--fault | --mirror]"; exit 2 ;;
    esac
done
if $fault && $mirror; then echo '请分开复测视频断流和屏幕镜像。'; exit 2; fi
if [[ ! -x "$python" || ! -x "$ANDROID_HOME/emulator/emulator" || ! -f "$HOME/.android/avd/jojooTV.ini" ]]; then
    echo "本机缺少测试环境，请参阅 tests/README.md。"
    exit 1
fi
if ! adb devices | grep -q "^$ANDROID_SERIAL[[:space:]]"; then
    echo "正在启动 jojooTV 模拟器…"
    options=(-port 5562 -no-metrics -no-boot-anim -no-snapshot -gpu host)
    if $headless; then options+=(-no-window); fi
    nohup "$ANDROID_HOME/emulator/emulator" @jojooTV "${options[@]}" >"$ANDROID_HOME/mac-test.log" 2>&1 </dev/null &
    pid=$!
fi
for ((n=0; n<90; n++)); do
    if [[ -n "${pid:-}" ]]; then kill -0 "$pid" 2>/dev/null || { tail "$ANDROID_HOME/mac-test.log"; exit 1; }; fi
    if [[ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]]; then break; fi
    sleep 2
done
[[ "$(adb emu avd name | head -1 | tr -d '\r')" = jojooTV ]] || { echo '模拟器不匹配，已停止。'; exit 1; }
[[ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ]] || { echo '模拟器尚未就绪。'; exit 1; }
adb shell pm path cc.jojoo.tv | grep -q '^package:' || { echo '需先在模拟器安装 jojoo。'; exit 1; }
adb shell am start -W -n cc.jojoo.tv/.CastActivity
port=$(adb forward tcp:0 tcp:17889)
trap 'adb forward --remove tcp:"$port" >/dev/null 2>&1 || true' EXIT
url="http://127.0.0.1:$port/device.xml"
for ((n=0; n<15; n++)); do
    if curl --noproxy '*' -fs --max-time 2 "$url" | grep -q '<friendlyName>jojoo</friendlyName>'; then break; fi
    sleep 1
done
[[ $n -lt 15 ]] || { echo '视频投屏服务未就绪，请确认电视在视频投屏模式。'; exit 1; }
if $mirror; then
    python3 tests/mirror.py "$ANDROID_HOME/doubletake/bin/native/darwin-arm64/doubletake"
    exit 0
fi
args=(--idle 12 --device "$url")
echo "将依次投放 MP4、暂停、跳转、投放 HLS。"
if $fault; then
    echo "测试途中视频源会停供 70 秒，画面将短暂停住。请等自动续播，测试用时约 2 分钟。"
else
    echo "测试用时约 40 秒。"
    args+=(--no-fault)
fi
"$python" tests/exercise.py "${args[@]}"
echo "测试通过。可关闭模拟器。"
