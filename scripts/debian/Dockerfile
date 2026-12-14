FROM docker.io/library/debian:13-slim
RUN apt-get -o APT::Update::Error-Mode=any update && \
    DEBIAN_FRONTEND=noninteractive apt-get install -y --no-install-recommends \
        build-essential pkg-config python3 openjdk-21-jre-headless \
        libjpeg-dev libwebp-dev libfreetype-dev libpng-dev zlib1g-dev && \
    rm -rf /var/lib/apt/lists/*
ENV PATH="/rust/bin:${PATH}" CARGO_NET_OFFLINE=true
WORKDIR /work
ENTRYPOINT ["python3", "-m", "scripts.package_debian"]
