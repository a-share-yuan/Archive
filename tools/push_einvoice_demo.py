#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""数电票 XML 入站推送联调脚本（外部业务系统对接参考实现）。

签名规则（与 ArchiveInboundService 一致）：
    canonical = <ts>.<channelCode>.<METHOD>.<path>.<digesthex(body)>
    signature = "<algorithm>=" + hmac_hex(secret, canonical)
    algorithm 为 sha256 或 sm3；body 摘要与 HMAC 必须使用同一算法。

用法：
    python tools/push_einvoice_demo.py --base http://localhost:8096 \
        --channel EINVOICE-DEMO --secret '<SHARED_SECRET>' \
        --voucher-no "记-2026-001" --algorithm sm3

注意：body 必须与签名时完全一致（UTF-8 原样字节），故本脚本先编码再发送。
SM3 需要 Python 的 OpenSSL 提供 sm3 摘要算法。
"""
import argparse
import hashlib
import hmac
import json
import time
import urllib.parse
import urllib.request

DEMO_XML = """<?xml version="1.0" encoding="UTF-8"?>
<EInvoice>
  <Header>
    <InvoiceNo>24312000000098765432</InvoiceNo>
    <InvoiceDate>2026-11-20</InvoiceDate>
  </Header>
  <Seller>
    <SellerName>中集来福士海洋工程有限公司</SellerName>
    <SellerTaxNo>91370200163000000X</SellerTaxNo>
  </Seller>
  <Buyer>
    <BuyerName>海洋石油工程股份有限公司</BuyerName>
    <BuyerTaxNo>91120000100000000Y</BuyerTaxNo>
  </Buyer>
  <AmountExclTax>88495.58</AmountExclTax>
  <TaxAmount>11504.42</TaxAmount>
  <AmountInclTax>100000.00</AmountInclTax>
</EInvoice>
"""


def digest_hex(algorithm: str, text: str) -> str:
    data = text.encode("utf-8")
    if algorithm == "sha256":
        return hashlib.sha256(data).hexdigest()
    if algorithm == "sm3":
        try:
            return hashlib.new("sm3", data).hexdigest()
        except ValueError as ex:
            raise SystemExit("当前 Python/OpenSSL 不支持 SM3，请升级运行时或改用 sha256") from ex
    raise ValueError(f"不支持的摘要算法: {algorithm}")


def hmac_hex(algorithm: str, secret: str, canonical: str) -> str:
    key = secret.encode("utf-8")
    data = canonical.encode("utf-8")
    if algorithm == "sha256":
        return hmac.new(key, data, hashlib.sha256).hexdigest()
    if algorithm == "sm3":
        try:
            return hmac.new(key, data, lambda value=b"": hashlib.new("sm3", value)).hexdigest()
        except ValueError as ex:
            raise SystemExit("当前 Python/OpenSSL 不支持 SM3，请升级运行时或改用 sha256") from ex
    raise ValueError(f"不支持的签名算法: {algorithm}")


def sign(secret: str, ts: int, channel: str, method: str, path: str, body: str,
         algorithm: str = "sha256") -> str:
    canonical = f"{ts}.{channel}.{method.upper()}.{path}.{digest_hex(algorithm, body)}"
    return f"{algorithm}={hmac_hex(algorithm, secret, canonical)}"


def push(base: str, channel: str, secret: str, voucher_no: str, xml: str,
         algorithm: str = "sha256") -> dict:
    path = "/api/inbound/einvoice"
    query = {}
    if voucher_no:
        query["voucherNo"] = voucher_no
    url = base.rstrip("/") + path + ("?" + urllib.parse.urlencode(query) if query else "")

    ts = int(time.time())
    # 签名用不带 query 的 path，与服务端 getRequestURI 去 query 口径一致
    signature = sign(secret, ts, channel, "POST", path, xml, algorithm)

    req = urllib.request.Request(url, data=xml.encode("utf-8"), method="POST")
    req.add_header("Content-Type", "application/xml; charset=UTF-8")
    req.add_header("X-Archive-Inbound-Channel", channel)
    req.add_header("X-Archive-Inbound-Ts", str(ts))
    req.add_header("X-Archive-Inbound-Signature", signature)
    with urllib.request.urlopen(req, timeout=30) as resp:
        return {"http": resp.status, "body": json.loads(resp.read().decode("utf-8"))}


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--base", default="http://localhost:8096")
    ap.add_argument("--channel", default="EINVOICE-DEMO")
    ap.add_argument("--secret", default="einvoice-demo-secret-2026")
    ap.add_argument("--voucher-no", default="记-2026-001")
    ap.add_argument("--xml-file", default=None, help="自定义 XML 文件路径（默认用内置演示票）")
    ap.add_argument("--algorithm", choices=("sha256", "sm3"), default="sha256", help="签名算法")
    args = ap.parse_args()

    if args.xml_file:
        with open(args.xml_file, encoding="utf-8") as fh:
            xml = fh.read()
    else:
        xml = DEMO_XML

    result = push(args.base, args.channel, args.secret, args.voucher_no, xml, args.algorithm)
    print(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
