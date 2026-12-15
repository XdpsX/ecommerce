import { Popover } from '@base-ui/react/popover'
import { CircleHelp } from 'lucide-react'
import { useEffect, useId, useRef, useState } from 'react'

export type FieldHelpProps = {
  ariaLabel: string
  text: string
  align?: 'start' | 'end'
  portalContainer?: React.ComponentProps<typeof Popover.Portal>['container']
}

export function FieldHelp({
  ariaLabel,
  text,
  align = 'start',
  portalContainer,
}: FieldHelpProps) {
  if (portalContainer) {
    return (
      <PortalFieldHelp
        ariaLabel={ariaLabel}
        text={text}
        align={align}
        portalContainer={portalContainer}
      />
    )
  }

  return <InlineFieldHelp ariaLabel={ariaLabel} text={text} align={align} />
}

function PortalFieldHelp({
  ariaLabel,
  text,
  align,
  portalContainer,
}: FieldHelpProps & {
  portalContainer: NonNullable<FieldHelpProps['portalContainer']>
}) {
  const tooltipId = useId()
  const pinned = useRef(false)
  const focusedRef = useRef(false)
  const [open, setOpen] = useState(false)

  return (
    <Popover.Root
      open={open}
      onOpenChange={(nextOpen, { reason }) => {
        if (reason === 'trigger-press') {
          if (!nextOpen && !pinned.current) {
            pinned.current = true

            return
          }
          pinned.current = nextOpen
        } else if (!nextOpen) {
          pinned.current = false
        }
        if (!nextOpen && reason === 'trigger-hover' && focusedRef.current)
          return

        setOpen(nextOpen)
      }}
    >
      <Popover.Trigger
        className="inline-grid size-[1.375rem] shrink-0 cursor-help place-items-center rounded-full border-0 bg-muted text-muted-foreground hover:bg-accent hover:text-accent-foreground focus-visible:outline-3 focus-visible:outline-offset-2 focus-visible:outline-ring/30 aria-expanded:bg-accent aria-expanded:text-accent-foreground [&_svg]:size-4"
        aria-label={ariaLabel}
        aria-haspopup={false}
        aria-describedby={open ? tooltipId : undefined}
        aria-expanded={open}
        openOnHover
        delay={0}
        closeDelay={180}
        onFocus={() => {
          focusedRef.current = true
          setOpen(true)
        }}
        onBlur={() => {
          focusedRef.current = false
          pinned.current = false
          setOpen(false)
        }}
      >
        <CircleHelp aria-hidden="true" />
      </Popover.Trigger>
      <Popover.Portal container={portalContainer}>
        <Popover.Positioner
          side="top"
          align={align}
          sideOffset={8}
          collisionPadding={8}
          collisionAvoidance={{ side: 'flip', align: 'shift' }}
          className="z-30"
        >
          <Popover.Popup
            initialFocus={false}
            id={tooltipId}
            role="tooltip"
            className="w-max max-w-[min(18rem,calc(100vw-2rem))] rounded-lg border border-border bg-popover px-3 py-2.5 text-[0.8125rem] leading-[1.45] font-normal break-words text-popover-foreground shadow-[var(--shadow-overlay)]"
          >
            {text}
          </Popover.Popup>
        </Popover.Positioner>
      </Popover.Portal>
    </Popover.Root>
  )
}

function InlineFieldHelp({ ariaLabel, text, align }: FieldHelpProps) {
  const tooltipId = useId()
  const [hovered, setHovered] = useState(false)
  const [focused, setFocused] = useState(false)
  const [pinned, setPinned] = useState(false)
  const [dismissed, setDismissed] = useState(false)
  const closeTimer = useRef<ReturnType<typeof setTimeout> | undefined>(
    undefined,
  )
  const open = !dismissed && (hovered || focused || pinned)

  const cancelClose = () => {
    if (closeTimer.current !== undefined) clearTimeout(closeTimer.current)
    closeTimer.current = undefined
  }
  const delayClose = () => {
    cancelClose()
    closeTimer.current = setTimeout(() => setHovered(false), 180)
  }

  useEffect(
    () => () => {
      if (closeTimer.current !== undefined) clearTimeout(closeTimer.current)
    },
    [],
  )

  return (
    <span
      className="relative inline-flex shrink-0"
      onMouseEnter={() => {
        cancelClose()
        setHovered(true)
        setDismissed(false)
      }}
      onMouseLeave={delayClose}
    >
      <button
        type="button"
        className="inline-grid size-[1.375rem] shrink-0 cursor-help place-items-center rounded-full border-0 bg-muted text-muted-foreground hover:bg-accent hover:text-accent-foreground focus-visible:outline-3 focus-visible:outline-offset-2 focus-visible:outline-ring/30 aria-expanded:bg-accent aria-expanded:text-accent-foreground [&_svg]:size-4"
        aria-label={ariaLabel}
        aria-describedby={open ? tooltipId : undefined}
        aria-expanded={open}
        onFocus={() => {
          setFocused(true)
          setDismissed(false)
        }}
        onBlur={() => setFocused(false)}
        onClick={() => {
          cancelClose()
          if (pinned) {
            setPinned(false)
            setHovered(false)
            setFocused(false)
            setDismissed(true)
          } else {
            setPinned(true)
            setDismissed(false)
          }
        }}
        onKeyDown={(event) => {
          if (event.key !== 'Escape') return
          event.preventDefault()
          event.stopPropagation()
          cancelClose()
          setPinned(false)
          setHovered(false)
          setFocused(false)
          setDismissed(true)
        }}
      >
        <CircleHelp aria-hidden="true" />
      </button>
      {open && (
        <span
          id={tooltipId}
          role="tooltip"
          className={`absolute bottom-[calc(100%+0.5rem)] z-30 w-max max-w-[min(18rem,calc(100vw-2rem))] rounded-lg border border-border bg-popover px-3 py-2.5 text-[0.8125rem] leading-[1.45] font-normal break-words text-popover-foreground shadow-[var(--shadow-overlay)] ${align === 'end' ? 'right-0 left-auto' : 'right-auto left-0'}`}
          onMouseEnter={cancelClose}
          onMouseLeave={delayClose}
        >
          {text}
        </span>
      )}
    </span>
  )
}
