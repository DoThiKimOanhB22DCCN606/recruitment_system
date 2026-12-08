#!/bin/sh
set -eu

mkdir -p /data/master

cat > /tmp/seaweed-s3.json <<EOF
{
  "identities": [
    {
      "name": "rms-local",
      "credentials": [
        {
          "accessKey": "${MINIO_ROOT_USER:-minioadmin}",
          "secretKey": "${MINIO_ROOT_PASSWORD:-minioadmin}"
        }
      ],
      "actions": ["Admin", "Read", "List", "Tagging", "Write"]
    }
  ]
}
EOF

exec /entrypoint.sh server \
  -s3 \
  -dir=/data \
  -master.dir=/data/master \
  -master.port=9333 \
  -master.port.grpc=19333 \
  -volume.port=8080 \
  -volume.port.grpc=18080 \
  -filer.port=8888 \
  -filer.port.grpc=18888 \
  -s3.port=9000 \
  -s3.config=/tmp/seaweed-s3.json
