import type { NextConfig } from "next";

const platformUrl = process.env.PLATFORM_URL ?? "http://localhost:8080";

const nextConfig: NextConfig = {
  devIndicators: false,
  // The browser talks to one origin, so session cookies stay bound to this host.
  async rewrites() {
    return [{ source: "/api/:path*", destination: `${platformUrl}/api/:path*` }];
  },
};

export default nextConfig;
