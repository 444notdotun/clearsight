export class PollHealth {
  private failures = 0
  offline = false

  record(ok: boolean): void {
    if (ok) {
      this.failures = 0
      this.offline = false
      return
    }
    this.failures += 1
    if (this.failures >= 3) {
      this.offline = true
    }
  }

  allowsRelease(): boolean {
    return !this.offline
  }
}
