/**
 * URL gốc của backend, đọc từ biến môi trường EXPO_PUBLIC_API_BASE_URL
 * (định nghĩa trong `.env.local` — xem `.env.example`).
 *
 * Mặc định trỏ vào bản deploy trên Railway (HTTPS công khai) nên điện thoại
 * dùng được từ bất kỳ Wi-Fi/4G nào mà không cần bật backend local.
 *
 * Muốn chạy với backend local thì đặt EXPO_PUBLIC_API_BASE_URL trong
 * `.env.local` thành IP LAN của máy chạy backend (không dùng "localhost":
 * trên điện thoại thật đó là chính điện thoại).
 */
export const API_BASE_URL =
  process.env.EXPO_PUBLIC_API_BASE_URL ??
  'https://datn-production-23653e44.up.railway.app/api/v1';
