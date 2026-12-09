import { describe, expect, it } from 'vitest'
import { passwordCharacterPattern } from './passwordRules'

describe('new password character policy', () => {
  it.each(['password123', 'Abc123!@', 'Mậtkhẩu123', '1234567a'])('accepts %s', password => {
    expect(passwordCharacterPattern.test(password)).toBe(true)
  })
  it.each(['abcdefgh', '12345678', '!!!!!!!!', 'abc!@#$%', '123!@#$%'])('rejects %s', password => {
    expect(passwordCharacterPattern.test(password)).toBe(false)
  })
})
