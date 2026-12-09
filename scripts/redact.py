#!/usr/bin/env python3
"""
抓包脱敏工具。

用法：
    python scripts/redact.py capture.har > sample.json
    python scripts/redact.py capture.har --keep-structure > sample.json

规则：
    - token / 手机号 / 订单号 / 设备串号：保留前 4 位与后 2 位
    - Authorization / sign / timestamp 头：整体替换为占位
    - 请求体里的 password / verify / token 字段：整体替换

目的：让贡献者可以安全地分享协议样本供他人补全文档与测试。
"""

import json
import re
import sys
import argparse

SENSITIVE_KEYS = {
    "token", "accesstoken", "authorization", "password", "pwd",
    "verify", "sign", "timestamp", "phone", "mobile",
    "unionid", "openid", "userid", "orderid", "orderno", "tradeno",
    "imei", "sn", "nqt", "deviceid", "machineid", "shopid",
    "cookie", "set-cookie", "x-sign", "x-timestamp",
}

# 只在请求体里敏感（响应体里的 code 是业务状态码，不能打码）
REQUEST_ONLY_SENSITIVE = {"code", "verify", "smscode"}

PHONE_RE = re.compile(r"\b1[3-9]\d{9}\b")
HEX_RE = re.compile(r"\b[0-9a-fA-F]{32,64}\b")
LONGNUM_RE = re.compile(r"\b\d{15,24}\b")


def mask(value: str) -> str:
    """保留前 4 与后 2，中间打码。太短则整体打码。"""
    if value is None:
        return value
    s = str(value)
    if len(s) <= 6:
        return "****"
    return f"{s[:4]}****{s[-2:]}"


def scrub_text(text: str) -> str:
    if not text:
        return text
    text = PHONE_RE.sub(lambda m: mask(m.group(0)), text)
    text = HEX_RE.sub(lambda m: mask(m.group(0)), text)
    text = LONGNUM_RE.sub(lambda m: mask(m.group(0)), text)
    return text


def scrub_value(key: str, value):
    lowered = key.lower()
    if lowered in SENSITIVE_KEYS:
        return mask(value) if isinstance(value, str) and len(value) < 200 else "****"
    if isinstance(value, str):
        return scrub_text(value)
    return value


def scrub(obj, parent_key=""):
    if isinstance(obj, dict):
        return {k: scrub_value(k, scrub(v, k)) if not isinstance(v, (dict, list))
                else scrub(v, k)
                for k, v in obj.items()}
    if isinstance(obj, list):
        return [scrub(v, parent_key) for v in obj]
    return obj


def parse_body(text: str, request_side: bool = False):
    """尽量把 form / json body 解析成 dict，失败则当纯文本脱敏。

    request_side=True 时额外打码验证码类字段（响应体的 code 是业务状态码，不能动）。
    """
    if not text:
        return text
    stripped = text.strip()

    def key_mask(k, v):
        if request_side and k.lower() in REQUEST_ONLY_SENSITIVE:
            return mask(v)
        return scrub_value(k, v)

    if stripped.startswith("{") or stripped.startswith("["):
        try:
            parsed = json.loads(stripped)
        except json.JSONDecodeError:
            return scrub_text(text)
        if request_side and isinstance(parsed, dict):
            return {k: key_mask(k, v) if not isinstance(v, (dict, list)) else scrub(v, k)
                    for k, v in parsed.items()}
        return scrub(parsed)

    if "=" in stripped and "&" in stripped:
        out = {}
        for pair in stripped.split("&"):
            if "=" not in pair:
                continue
            k, _, v = pair.partition("=")
            out[k] = key_mask(k, v)
        return out
    return scrub_text(text)


def main():
    ap = argparse.ArgumentParser(description="脱敏抓包文件")
    ap.add_argument("har", help="待处理的 .har 文件")
    ap.add_argument("--pretty", action="store_true", default=True,
                    help="格式化输出（默认开启）")
    args = ap.parse_args()

    # utf-8-sig：兼容 Windows 下带 BOM 导出的 HAR
    with open(args.har, "r", encoding="utf-8-sig", errors="replace") as f:
        data = json.load(f)

    entries = data.get("log", {}).get("entries", [])
    result = []

    for entry in entries:
        req = entry.get("request", {})
        resp = entry.get("response", {})

        headers = {}
        for h in req.get("headers", []):
            name = h.get("name", "")
            value = h.get("value", "")
            headers[name] = "****" if name.lower() in SENSITIVE_KEYS else scrub_text(value)

        record = {
            "method": req.get("method"),
            "url": scrub_text(req.get("url", "")),
            "headers": headers,
            "requestBody": parse_body(
                (req.get("postData", {}) or {}).get("text", ""), request_side=True),
            "status": resp.get("status"),
            "responseBody": parse_body(
                ((resp.get("content", {}) or {}).get("text") or "")[:8000]),
        }
        result.append(record)

    json.dump(result, sys.stdout, ensure_ascii=False,
              indent=2 if args.pretty else None)


if __name__ == "__main__":
    main()
