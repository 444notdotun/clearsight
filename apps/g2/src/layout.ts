export type Blocks = {
  header: string
  body: string
  hint: string
}

export function pairScreen(code: string): Blocks {
  const spaced = code.length === 6 ? `${code.slice(0, 3)} ${code.slice(3)}` : code
  return {
    header: 'CLEARSIGHT PAIR',
    body: [`Code ${spaced}`, 'Enter it on the sandbox', 'page within 5:00'].join('\n'),
    hint: 'Double press: exit',
  }
}

export function offlineScreen(): Blocks {
  return {
    header: 'OFFLINE',
    body: 'No connection\nRelease is locked',
    hint: 'Waiting for the server',
  }
}

export function holdScreen(): Blocks {
  return {
    header: 'HOLDING',
    body: 'Hold to release\n[##########]',
    hint: 'Keep holding',
  }
}

export function withinLayout(blocks: Blocks): boolean {
  const lines = [blocks.header, ...blocks.body.split('\n'), blocks.hint]
  const total = blocks.header.length + blocks.body.length + blocks.hint.length
  return total <= 139 && lines.every((line) => line.length <= 29 && [...line].every((ch) => ch.charCodeAt(0) < 127))
}
