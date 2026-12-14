const amountFormat = new Intl.NumberFormat('en-US', {
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
})

const dateTimeFormat = new Intl.DateTimeFormat('en-GB', { dateStyle: 'medium', timeStyle: 'short' })

export function money(amount: number, currency: string): string {
  return `${amountFormat.format(amount)} ${currency}`
}

export function dateTime(iso: string): string {
  return dateTimeFormat.format(new Date(iso))
}

/** Turns a backend constant into text: PENDING becomes Pending. */
export function label(constant: string): string {
  return constant.charAt(0) + constant.slice(1).toLowerCase()
}
