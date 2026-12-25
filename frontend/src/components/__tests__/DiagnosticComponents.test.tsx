import { describe, it, expect } from 'vitest'
import { render, screen } from '../../test/test-utils'
import { StatusChip } from '../DiagnosticComponents'

describe('StatusChip', () => {
  it.each(['APPLIED', 'PENDING_CONFIRMATION'])('shows %s as waiting, not as failed', (status) => {
    render(<StatusChip status={status} />)

    expect(screen.getByText(status)).toBeInTheDocument()
    expect(screen.getByTestId('HourglassTopIcon')).toBeInTheDocument()
    expect(screen.queryByTestId('ErrorIcon')).not.toBeInTheDocument()
  })

  it('shows a failed repair as failed', () => {
    render(<StatusChip status="FAILED" />)

    expect(screen.getByTestId('ErrorIcon')).toBeInTheDocument()
  })
})
