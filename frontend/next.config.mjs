export default {
  output: 'standalone',
  poweredByHeader: false,
  async rewrites() {
    const origin = process.env.API_ORIGIN || 'http://localhost:8080'
    return [{source:'/api/:path*',destination:origin+'/api/:path*'}]
  }
}
