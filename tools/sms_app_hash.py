"""
Prints the 11-character app hash the sign-in SMS must end with, so Android's SMS Retriever
hands the SMS to TotoTwende and the code fills itself in (contract: POST /parent/otp/request).

The hash depends on the package name and the signing certificate, so each build signed with
a different key has its own hash. Give the server the hash of the key that signs the builds
parents install (with Play App Signing: the app signing key's certificate from the Play
Console, saved as a .der or .pem file).

    python tools/sms_app_hash.py                                  # debug key, debug app id
    python tools/sms_app_hash.py --cert play-app-signing.der      # a certificate file
    python tools/sms_app_hash.py --keystore tototwende-release.jks --alias tototwende
        (asks keytool for the store password)

Algorithm (Google's AppSignatureHelper): SHA-256 of "<package> <certificate in lower-case
hex>", first 9 bytes, Base64 without padding, first 11 characters.
"""
import argparse
import base64
import hashlib
import os
import re
import subprocess
import sys

RELEASE_ID = "com.eelam.tototwende"
DEBUG_ID = "com.eelam.tototwende.debug"


def app_hash(package, cert_der):
    digest = hashlib.sha256((package + " " + cert_der.hex()).encode("utf-8")).digest()
    return base64.b64encode(digest[:9]).decode("ascii")[:11]


def read_cert(path):
    data = open(path, "rb").read()
    if b"-----BEGIN CERTIFICATE-----" in data:
        body = re.search(rb"-----BEGIN CERTIFICATE-----(.+?)-----END CERTIFICATE-----", data, re.S).group(1)
        return base64.b64decode(b"".join(body.split()))
    return data


def keystore_cert(keystore, alias, storepass=None):
    cmd = ["keytool", "-exportcert", "-keystore", keystore, "-alias", alias]
    if storepass:
        cmd += ["-storepass", storepass]
    return subprocess.run(cmd, check=True, stdout=subprocess.PIPE).stdout


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--cert", help="signing certificate (.der or .pem)")
    ap.add_argument("--keystore", help="keystore holding the signing key")
    ap.add_argument("--alias", default="tototwende")
    ap.add_argument("--package", help="application id (default: release id, or the debug id for the debug key)")
    args = ap.parse_args()

    if args.cert:
        cert, package = read_cert(args.cert), args.package or RELEASE_ID
    elif args.keystore:
        cert, package = keystore_cert(args.keystore, args.alias), args.package or RELEASE_ID
    else:
        debug = os.path.join(os.path.expanduser("~"), ".android", "debug.keystore")
        if not os.path.isfile(debug):
            sys.exit("No --cert or --keystore given and no debug keystore at " + debug)
        cert, package = keystore_cert(debug, "androiddebugkey", "android"), args.package or DEBUG_ID
    print("%s  %s" % (app_hash(package, cert), package))


if __name__ == "__main__":
    main()
