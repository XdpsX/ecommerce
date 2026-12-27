export default {
  poweredByHeader: false,
  logging: { incomingRequests: false },
  async redirects() {
    return [{ source: "/", destination: "/vi", permanent: false }];
  },
  async headers() {
    return [
      {
        source: "/:path*",
        headers: [
          {
            key: "Content-Security-Policy",
            value: `img-src 'self' https://res.cloudinary.com data:; frame-ancestors 'none'; base-uri 'none'; form-action 'self' ${new URL(process.env.IDENTITY_ISSUER ?? "http://localhost:9000").origin}/connect/logout`,
          },
          { key: "Referrer-Policy", value: "same-origin" },
        ],
      },
    ];
  },
};
