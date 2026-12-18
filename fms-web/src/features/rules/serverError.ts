/** Backend messages quote the bad key ("profile param 'q10' must ..."): attach the message to that field when the form has it. */
export function mapServerError(message: string, keys: string[]): { field: string | null; message: string } {
  for (const match of message.matchAll(/'([^']+)'/g)) {
    if (keys.includes(match[1])) return { field: match[1], message };
  }
  return { field: null, message };
}
