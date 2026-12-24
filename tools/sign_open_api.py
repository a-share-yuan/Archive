#!/usr/bin/env python3
"""外部凭证开放 API 签名生成器（供调用方离线生成 URL sign）。

用法：
    python sign_open_api.py --secret '<SHARED_SECRET>' --ts 1795591194 \
        --tenant 1 --voucher '记-2026-001' --algorithm sm3

输出：sha256=<hex> 或 sm3=<hex>（直接作为 URL 的 sign 参数）
签名原文 = "<ts>.<tenantId>.<voucherNo>"
SM3 需要 Python 的 OpenSSL 提供 sm3 摘要算法。
"""
import argparse
import hashlib
import hmac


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


def sign(secret: str, ts: str, tenant: str, voucher: str, algorithm: str = "sha256") -> str:
    canonical = f"{ts}.{tenant}.{voucher}"
    return f"{algorithm}={hmac_hex(algorithm, secret, canonical)}"


def main():
    p = argparse.ArgumentParser(description="外部凭证开放 API 签名生成器")
    p.add_argument("--secret", required=True, help="共享密钥（>=32字节）")
    p.add_argument("--ts", required=True, help="Unix 秒时间戳（当前时间，5分钟内有效）")
    p.add_argument("--tenant", required=True, help="租户ID")
    p.add_argument("--voucher", required=True, help="凭证号")
    p.add_argument("--algorithm", choices=("sha256", "sm3"), default="sha256", help="签名算法")
    a = p.parse_args()
    print(sign(a.secret, a.ts, a.tenant, a.voucher, a.algorithm))


if __name__ == "__main__":
    main()
