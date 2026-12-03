"""Start the TLS bridge and export credentials for Android's file picker."""
import argparse
import asyncio
import base64
import datetime as dt
import ipaddress
import json
import os
from pathlib import Path
import secrets
import socket
import ssl
import tempfile

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.x509.oid import NameOID


def atomic_write(path, data):
    with tempfile.NamedTemporaryFile(dir=path.parent, delete=False) as f:
        tmp = Path(f.name)
        try:
            f.write(data)
        finally:
            f.close()
    try:
        tmp.replace(path)
    finally:
        tmp.unlink(missing_ok=True)


def identity(directory, address, port):
    directory.mkdir(parents=True, exist_ok=True)
    pem = directory / f"identity-{address}.pem"
    secret = directory / "token.txt"
    if not pem.exists():
        key = ec.generate_private_key(ec.SECP256R1())
        name = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, "Azo Connect")])
        now = dt.datetime.now(dt.timezone.utc)
        cert = (x509.CertificateBuilder().subject_name(name).issuer_name(name)
                .public_key(key.public_key()).serial_number(x509.random_serial_number())
                .not_valid_before(now - dt.timedelta(days=1))
                .not_valid_after(now + dt.timedelta(days=730))
                .add_extension(x509.SubjectAlternativeName([x509.IPAddress(address)]), False)
                .sign(key, hashes.SHA256()))
        atomic_write(pem, cert.public_bytes(serialization.Encoding.PEM) +
                     key.private_bytes(serialization.Encoding.PEM,
                                       serialization.PrivateFormat.PKCS8,
                                       serialization.NoEncryption()))
    if not secret.exists():
        atomic_write(secret, secrets.token_urlsafe(32).encode())
    cert = x509.load_pem_x509_certificate(pem.read_bytes())
    profile = {"host": str(address), "port": port, "token": secret.read_text().strip(),
               "certificate": base64.b64encode(cert.public_bytes(serialization.Encoding.DER)).decode()}
    profile_path = directory / "azo-pairing.json"
    atomic_write(profile_path, json.dumps(profile).encode())
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.minimum_version = ssl.TLSVersion.TLSv1_2
    context.load_cert_chain(pem)
    return profile_path, profile["token"], context


def main():
    from agent import main as serve_agent
    parser = argparse.ArgumentParser()
    parser.add_argument("--host", help="PC's Wi-Fi, Ethernet or USB tether IPv4 address")
    parser.add_argument("--port", type=int, default=8765)
    parser.add_argument("--gamepad", action="store_true", help="Enable optional virtual Xbox controller")
    args = parser.parse_args()
    pad = None
    if args.gamepad:
        try:
            import vgamepad
            pad = vgamepad.VX360Gamepad()
        except (ImportError, OSError, AssertionError, RuntimeError) as exc:
            parser.error(f"Virtual controller unavailable: {exc}")
    host = args.host
    if host is None:
        addresses = sorted({a[4][0] for a in socket.getaddrinfo(socket.gethostname(), None,
                            socket.AF_INET) if not a[4][0].startswith("127.")})
        print("PC addresses:", ", ".join(addresses) or "see ipconfig")
        host = input("IPv4 address on the same network as your phone: ").strip()
    address = ipaddress.IPv4Address(host)
    if not (address.is_private and not (address.is_loopback or address.is_unspecified
                                        or address.is_multicast or address.is_reserved)):
        parser.error("Choose the PC's private network interface address.")
    if not 1 <= args.port <= 65535:
        parser.error("Port must be between 1 and 65535.")
    directory = Path(os.environ["LOCALAPPDATA"]) / "Azo Connect"
    path, token, context = identity(directory, address, args.port)
    os.environ.update(AZO_TOKEN=token, AZO_HOST=str(address), AZO_PORT=str(args.port))
    print(f"Copy ONLY this pairing file privately to your phone and import it in Azo Connect:\n{path}")
    asyncio.run(serve_agent(context, pad))


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        pass
