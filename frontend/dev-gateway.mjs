export function resolveGateway(target = process.env.DEV_API_TARGET) {
  return new URL(target || 'http://127.0.0.1:8080');
}
