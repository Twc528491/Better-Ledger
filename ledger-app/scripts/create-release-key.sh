#!/usr/bin/env bash
# 创建 Better Ledger 的正式签名密钥（每个发布者只运行一次）。
# - 生成 PKCS12 密钥库，默认 ~/Keystores/better-ledger-release.jks，可用第一个参数指定路径；
# - 把路径、别名与密码写入用户级 Gradle 配置（~/.gradle/gradle.properties），不进仓库；
# - 已有密钥文件或已有配置时直接退出，绝不覆盖。
# 换电脑时不要再运行本脚本：把原来的密钥文件复制过去，再照 README「正式签名」写入同样的四行配置。
set -euo pipefail

KEYSTORE="${1:-$HOME/Keystores/better-ledger-release.jks}"
ALIAS="better-ledger"
GRADLE_HOME_DIR="${GRADLE_USER_HOME:-$HOME/.gradle}"
PROPS="$GRADLE_HOME_DIR/gradle.properties"

case "$KEYSTORE" in
  /*) ;;
  *) KEYSTORE="$PWD/$KEYSTORE" ;;
esac

fail() { echo "$1" >&2; exit 1; }

# gradle.properties 按 ISO-8859-1 读取：路径与密码只接受 ASCII 可见字符。
has_unsupported_chars() { printf '%s' "$1" | LC_ALL=C grep -q "[^$2]"; }

KEYTOOL="keytool"
if [[ -n "${JAVA_HOME:-}" && -x "$JAVA_HOME/bin/keytool" ]]; then
  KEYTOOL="$JAVA_HOME/bin/keytool"
fi
command -v "$KEYTOOL" >/dev/null || fail "找不到 keytool：请先安装 JDK 或设置 JAVA_HOME。"

[[ -e "$KEYSTORE" ]] && fail "已存在 $KEYSTORE，不会覆盖。"
if [[ -f "$PROPS" ]] && grep -q '^BETTER_LEDGER_' "$PROPS"; then
  fail "$PROPS 中已有 BETTER_LEDGER_* 配置：本机已设置过正式签名，不会重复创建。"
fi
if has_unsupported_chars "$KEYSTORE" ' -~' || [[ "$KEYSTORE" == *\\* ]]; then
  fail "密钥文件路径只能包含英文字符，请用第一个参数换一个路径。"
fi

cat <<EOF
将创建一把全新的正式签名密钥：
  密钥文件：$KEYSTORE
  配置写入：$PROPS
如果你已经有 Better Ledger 的正式密钥（例如在另一台电脑上），请不要继续，而是把那把密钥复制过来：
用新密钥签名的版本无法覆盖升级旧密钥签名的版本。
EOF
read -r -p "确认创建？输入 yes 继续：" answer
[[ "$answer" == "yes" ]] || fail "已取消。"

echo
echo "设置密码：至少 8 位，只用英文字母、数字和常见符号（不含空格和反斜杠）。输入时不会显示。"
read -r -s -p "密码：" pw
echo
read -r -s -p "再输入一次：" pw2
echo
[[ "$pw" == "$pw2" ]] || fail "两次输入不一致，未创建任何文件。"
(( ${#pw} >= 8 )) || fail "密码太短，未创建任何文件。"
if has_unsupported_chars "$pw" '!-~' || [[ "$pw" == *\\* ]]; then
  fail "密码含有空格、反斜杠或非英文字符，未创建任何文件。"
fi

mkdir -p "$(dirname "$KEYSTORE")"
export BL_STOREPASS="$pw"
"$KEYTOOL" -genkeypair -keystore "$KEYSTORE" -storetype PKCS12 -alias "$ALIAS" \
  -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Better Ledger" \
  -storepass:env BL_STOREPASS
chmod 600 "$KEYSTORE"

mkdir -p "$GRADLE_HOME_DIR"
touch "$PROPS"
chmod 600 "$PROPS"
if [[ -s "$PROPS" && -n "$(tail -c1 "$PROPS")" ]]; then
  echo >> "$PROPS"
fi
{
  echo "# Better Ledger 正式签名（由 create-release-key.sh 写入；不要提交到任何仓库）"
  echo "BETTER_LEDGER_STORE_FILE=$KEYSTORE"
  echo "BETTER_LEDGER_STORE_PASSWORD=$pw"
  echo "BETTER_LEDGER_KEY_ALIAS=$ALIAS"
  echo "BETTER_LEDGER_KEY_PASSWORD=$pw"
} >> "$PROPS"

echo
echo "已创建。证书 SHA-256 指纹："
"$KEYTOOL" -list -v -keystore "$KEYSTORE" -storepass:env BL_STOREPASS -alias "$ALIAS" | grep -E 'SHA256:' || true
unset BL_STOREPASS pw pw2

cat <<EOF

请马上备份：把 $KEYSTORE 和密码一起存到安全的地方（例如密码管理器、加密网盘）。
丢失密钥或忘记密码后，就再也发布不了能覆盖升级的新版本；密钥泄露则别人可以冒充你发布更新。
EOF
