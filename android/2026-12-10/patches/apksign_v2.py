#!/usr/bin/env python3
"""Minimalny podpis APK Signature Scheme v2 (RSA PKCS#1 v1.5 + SHA-256).
Użycie: apksign_v2.py key.pk8 cert.pem in-aligned.apk out.apk"""
import sys, struct, hashlib
from cryptography.hazmat.primitives import serialization, hashes
from cryptography.hazmat.primitives.asymmetric import padding
from cryptography import x509

ALG = 0x0103  # RSASSA-PKCS1-v1_5 SHA2-256
lp = lambda b: struct.pack('<I', len(b)) + b

def eocd_offset(d):
    i = d.rfind(b'PK\x05\x06', max(0, len(d) - 65557))
    assert i >= 0, 'brak EOCD'; return i

def chunks_digest(sections):
    out = []
    for s in sections:
        for i in range(0, len(s), 1 << 20):
            c = s[i:i + (1 << 20)]
            out.append(hashlib.sha256(b'\xa5' + struct.pack('<I', len(c)) + c).digest())
    return hashlib.sha256(b'\x5a' + struct.pack('<I', len(out)) + b''.join(out)).digest()

def main(keyf, certf, inp, outp):
    key = serialization.load_der_private_key(open(keyf, 'rb').read(), None)
    cert = x509.load_pem_x509_certificate(open(certf, 'rb').read())
    cert_der = cert.public_bytes(serialization.Encoding.DER)
    pub = key.public_key().public_bytes(serialization.Encoding.DER, serialization.PublicFormat.SubjectPublicKeyInfo)
    assert pub == cert.public_key().public_bytes(serialization.Encoding.DER, serialization.PublicFormat.SubjectPublicKeyInfo), 'klucz nie pasuje do certyfikatu'
    d = open(inp, 'rb').read()
    e = eocd_offset(d)
    cd_size, cd_off = struct.unpack('<II', d[e + 12:e + 20])
    assert cd_off + cd_size == e, 'nieoczekiwany układ ZIP (już podpisany?)'
    assert d[cd_off - 16:cd_off] != b'APK Sig Block 42', 'APK już zawiera blok podpisu'
    s1, s3, s4 = d[:cd_off], d[cd_off:e], d[e:]
    digest = chunks_digest([s1, s3, s4])
    signed = lp(lp(struct.pack('<I', ALG) + lp(digest))) + lp(lp(cert_der)) + lp(b'')
    sig = key.sign(signed, padding.PKCS1v15(), hashes.SHA256())
    signer = lp(signed) + lp(lp(struct.pack('<I', ALG) + lp(sig))) + lp(pub)
    v2 = lp(lp(signer))
    pair = struct.pack('<Q', len(v2) + 4) + struct.pack('<I', 0x7109871a) + v2
    size = len(pair) + 8 + 16
    block = struct.pack('<Q', size) + pair + struct.pack('<Q', size) + b'APK Sig Block 42'
    s4n = s4[:16] + struct.pack('<I', cd_off + len(block)) + s4[20:]
    open(outp, 'wb').write(s1 + block + s3 + s4n)
    print('podpisano v2:', outp, 'cert SHA-256', hashlib.sha256(cert_der).hexdigest())

if __name__ == '__main__':
    main(*sys.argv[1:5])
