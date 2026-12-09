export const passwordCharacterPattern = /^(?=[\s\S]*\p{L})(?=[\s\S]*[0-9])[\s\S]*$/u
export const passwordCharacterMessage = 'Mật khẩu phải có ít nhất một chữ và một số.'
export const passwordCharacterRule = { pattern: passwordCharacterPattern, message: passwordCharacterMessage }
