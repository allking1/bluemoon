/** Chữ viết tắt cho avatar: chữ đầu của từ đầu và từ cuối ("Nguyễn Văn An" → "NA"). */
export function initials(name: string): string {
  const words = name.trim().split(/\s+/).filter(Boolean)
  if (words.length === 0) return '?'
  const first = words[0].charAt(0)
  const last = words.length > 1 ? words[words.length - 1].charAt(0) : (words[0].charAt(1) ?? '')
  return (first + last).toLocaleUpperCase('vi')
}
