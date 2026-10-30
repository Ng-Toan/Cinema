const messages:Record<string,string>={
  GOOGLE_VERIFICATION_EXPIRED:'Lần xác minh Google đã hết hạn. Vui lòng xác minh Google lại.',
  SUBJECT_MISMATCH:'Tài khoản Google được chọn không khớp tài khoản đã liên kết.',
  SECURITY_VERSION_CHANGED:'Thông tin bảo mật đã thay đổi. Vui lòng bắt đầu lại.',
  SESSION_INVALID:'Phiên Cinema đã hết hạn hoặc thay đổi. Vui lòng đăng nhập lại.',
  COOKIE_MISSING:'Không tìm thấy phiên xác minh Google của trình duyệt. Vui lòng bắt đầu lại.',
  FLOW_UNAVAILABLE:'Yêu cầu xác minh đã hết hạn hoặc không còn khả dụng. Vui lòng bắt đầu lại.',
  REQUEST_UNAVAILABLE:'Yêu cầu xác minh đã được dùng hoặc không còn khả dụng. Vui lòng bắt đầu lại.',
  STATE_MISMATCH:'Không thể xác nhận yêu cầu Google này thuộc phiên vừa bắt đầu. Vui lòng bắt đầu lại.',
  FLOW_PHASE_INVALID:'Yêu cầu xác minh không còn hiệu lực. Vui lòng bắt đầu lại.',
  NONCE_INVALID:'Không thể xác nhận bằng chứng Google của lần xác minh này. Vui lòng bắt đầu lại.',
  ID_TOKEN_INVALID:'Không thể xác minh danh tính Google. Vui lòng thử lại.',
  TOKEN_EXCHANGE_FAILED:'Chưa thể hoàn tất kết nối xác minh với Google. Vui lòng thử lại.',
  PROVIDER_FAILED:'Google chưa hoàn tất xác minh. Vui lòng thử lại.',
  CALLBACK_FAILED:'Không thể hoàn tất xác minh Google. Vui lòng thử lại.',
}
export function googleFailureMessage(code:string|null){
  return code&&Object.hasOwn(messages,code)?`${messages[code]} (Mã: ${code})`:'Không thể xác minh Google. Vui lòng thử lại.'
}
