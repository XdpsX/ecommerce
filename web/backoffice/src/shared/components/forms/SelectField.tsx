import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/shared/components/ui/select'
import { cn } from '@/shared/utils'
import type { ComponentProps } from 'react'

type SelectFieldProps = {
  id?: string
  value: string
  options: { value: string; label: string }[]
  onValueChange: (value: string) => void
  disabled?: boolean
  className?: string
  portalContainer?: ComponentProps<typeof SelectContent>['portalContainer']
}

export function SelectField({
  id,
  value,
  options,
  onValueChange,
  disabled,
  className,
  portalContainer,
}: SelectFieldProps) {
  return (
    <Select
      value={value}
      onValueChange={(next) => {
        if (next !== null) onValueChange(next)
      }}
      disabled={disabled}
      modal={false}
      items={options}
    >
      <SelectTrigger
        size="form"
        id={id}
        className={cn(
          'w-full rounded-md bg-background px-3 disabled:border-input disabled:bg-muted disabled:text-muted-foreground disabled:opacity-100',
          className,
        )}
      >
        <SelectValue>
          {options.find((option) => option.value === value)?.label ?? value}
        </SelectValue>
      </SelectTrigger>
      <SelectContent
        portalContainer={portalContainer}
        align="start"
        alignItemWithTrigger={false}
        className="max-h-[min(20rem,var(--available-height))]"
      >
        {options.map((option) => (
          <SelectItem
            key={option.value}
            value={option.value}
            title={option.label}
          >
            {option.label}
          </SelectItem>
        ))}
      </SelectContent>
    </Select>
  )
}
