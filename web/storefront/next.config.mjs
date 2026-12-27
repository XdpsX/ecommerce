export default {
  poweredByHeader: false,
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
            value:
              "img-src 'self' https://res.cloudinary.com data:; frame-ancestors 'none'; base-uri 'none'; form-action 'self'",
          },
          { key: "Referrer-Policy", value: "no-referrer" },
        ],
      },
    ];
  },
};
