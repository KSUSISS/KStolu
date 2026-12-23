// Same default as compose.yaml. Call after loading server/.env.
export function dockerDbPort() {
  const port = Number(process.env.KSTOLU_DB_PORT || 15438)
  if (!Number.isInteger(port) || port < 1 || port > 65535) {
    throw new Error('В server/.env укажи KSTOLU_DB_PORT от 1 до 65535')
  }
  return port
}
