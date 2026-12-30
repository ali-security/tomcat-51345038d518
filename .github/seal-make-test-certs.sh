#!/usr/bin/env bash
# Regenerates the TLS test PKI in test/org/apache/tomcat/util/net.
#
# The committed localhost (RSA + EC) certificates expired in Feb 2023 and the
# user1 client certificate in Aug 2023. The test CA private key is not in the
# repository, so the whole PKI (CA, server and client certificates) is
# regenerated with the same subjects, aliases, key types, passwords and file
# encodings as described in keystore-info.txt. Run from the source root.
set -euo pipefail

DIR=test/org/apache/tomcat/util/net
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
OPENSSL=/usr/bin/openssl
STOREPASS=changeit
DAYS=3650

CA_SUBJ="/C=US/ST=MA/L=Wakefield/O=The Apache Software Foundation/OU=Apache Tomcat PMC/CN=Apache Tomcat Test CA"
LH_SUBJ="/C=US/ST=DE/L=Wilmington/O=The Apache Software Foundation/OU=Apache Tomcat PMC/CN=localhost"
U1_SUBJ="/C=US/ST=DE/L=Wilmington/O=The Apache Software Foundation/OU=Apache Tomcat PMC/CN=user1"

cat > "$WORK/ext.cnf" <<'EOF'
[ ca_ext ]
basicConstraints = critical, CA:TRUE
keyUsage = critical, keyCertSign, cRLSign
subjectKeyIdentifier = hash
[ server_ext ]
basicConstraints = CA:FALSE
subjectAltName = DNS:localhost, IP:127.0.0.1
subjectKeyIdentifier = hash
authorityKeyIdentifier = keyid
[ client_ext ]
basicConstraints = CA:FALSE
subjectKeyIdentifier = hash
authorityKeyIdentifier = keyid
EOF

# --- CA (4096-bit RSA, self-signed) ---------------------------------------
$OPENSSL genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:4096 -out "$WORK/ca-key.pem"
$OPENSSL req -new -x509 -sha256 -days $DAYS -key "$WORK/ca-key.pem" -subj "$CA_SUBJ" \
    -config "$WORK/ext.cnf" -extensions ca_ext -out "$WORK/ca-cert.pem"

sign() { # $1=csr $2=out $3=extsection $4=digest
    $OPENSSL x509 -req -in "$1" -CA "$WORK/ca-cert.pem" -CAkey "$WORK/ca-key.pem" \
        -CAcreateserial -days $DAYS -"$4" -extfile "$WORK/ext.cnf" -extensions "$3" -out "$2"
}

# --- localhost RSA (PKCS#8 "BEGIN PRIVATE KEY", as committed) ---------------
$OPENSSL genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out "$WORK/localhost-rsa-key.pem"
$OPENSSL req -new -key "$WORK/localhost-rsa-key.pem" -subj "$LH_SUBJ" -out "$WORK/localhost-rsa.csr"
sign "$WORK/localhost-rsa.csr" "$WORK/localhost-rsa-cert.pem" server_ext sha256

# --- localhost EC P-256 (SEC1 with "EC PARAMETERS" block, as committed) -----
$OPENSSL ecparam -name prime256v1 -genkey -out "$WORK/localhost-ec-key.pem"
$OPENSSL req -new -key "$WORK/localhost-ec-key.pem" -subj "$LH_SUBJ" -out "$WORK/localhost-ec.csr"
sign "$WORK/localhost-ec.csr" "$WORK/localhost-ec-cert.pem" server_ext sha256

# --- user1 client (RSA 2048, SHA512) ----------------------------------------
$OPENSSL genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out "$WORK/user1-key.pem"
$OPENSSL req -new -key "$WORK/user1-key.pem" -subj "$U1_SUBJ" -out "$WORK/user1.csr"
sign "$WORK/user1.csr" "$WORK/user1-cert.pem" client_ext sha512

# --- JKS stores -------------------------------------------------------------
to_jks() { # $1=key $2=cert $3=alias $4=out.jks $5=keypass $6=chain(0/1)
    local chainopt=()
    if [ "$6" = 1 ]; then chainopt=(-certfile "$WORK/ca-cert.pem"); fi
    $OPENSSL pkcs12 -export -inkey "$1" -in "$2" "${chainopt[@]}" -name "$3" \
        -keypbe PBE-SHA1-3DES -certpbe PBE-SHA1-3DES -macalg sha1 \
        -passout pass:"$5" -out "$WORK/tmp.p12"
    rm -f "$4"
    keytool -importkeystore -noprompt -srckeystore "$WORK/tmp.p12" -srcstoretype PKCS12 \
        -srcstorepass "$5" -srcalias "$3" -destkeystore "$4" -deststoretype JKS \
        -deststorepass $STOREPASS -destkeypass "$5" -destalias "$3"
}

rm -f "$DIR/ca.jks"
keytool -importcert -noprompt -alias ca -file "$WORK/ca-cert.pem" \
    -keystore "$DIR/ca.jks" -storetype JKS -storepass $STOREPASS
to_jks "$WORK/localhost-rsa-key.pem" "$WORK/localhost-rsa-cert.pem" tomcat "$DIR/localhost-rsa.jks" $STOREPASS 1
to_jks "$WORK/localhost-rsa-key.pem" "$WORK/localhost-rsa-cert.pem" tomcat "$DIR/localhost-rsa-copy1.jks" tomcatpass 1
to_jks "$WORK/localhost-ec-key.pem" "$WORK/localhost-ec-cert.pem" tomcat "$DIR/localhost-ec.jks" $STOREPASS 0
to_jks "$WORK/user1-key.pem" "$WORK/user1-cert.pem" user1 "$DIR/user1.jks" $STOREPASS 0

cp "$WORK/ca-cert.pem" "$WORK/localhost-rsa-cert.pem" "$WORK/localhost-rsa-key.pem" \
   "$WORK/localhost-ec-cert.pem" "$WORK/localhost-ec-key.pem" "$DIR/"

# --- CRLs (only once a later patch adds TestCrlSupport) ---------------------
# The CRLs must be signed by the regenerated CA; populated-crl.pem revokes user1.
if [ -f "$DIR/TestCrlSupport.java" ]; then
    mkdir -p "$WORK/ca/newcerts"
    : > "$WORK/ca/index.txt"
    echo 1000 > "$WORK/ca/crlnumber"
    cat > "$WORK/ca.cnf" <<EOF
[ ca ]
default_ca = test_ca
[ test_ca ]
dir = $WORK/ca
database = \$dir/index.txt
new_certs_dir = \$dir/newcerts
crlnumber = \$dir/crlnumber
certificate = $WORK/ca-cert.pem
private_key = $WORK/ca-key.pem
default_md = sha256
default_crl_days = $DAYS
policy = policy_any
[ policy_any ]
commonName = supplied
EOF
    $OPENSSL ca -batch -config "$WORK/ca.cnf" -gencrl -out "$DIR/empty-crl.pem"
    $OPENSSL ca -batch -config "$WORK/ca.cnf" -revoke "$WORK/user1-cert.pem"
    $OPENSSL ca -batch -config "$WORK/ca.cnf" -gencrl -out "$DIR/populated-crl.pem"
fi

echo "Regenerated test PKI in $DIR:"
for f in ca-cert.pem localhost-rsa-cert.pem localhost-ec-cert.pem; do
    $OPENSSL x509 -in "$DIR/$f" -noout -subject -enddate
done
$OPENSSL x509 -in "$WORK/user1-cert.pem" -noout -subject -enddate
