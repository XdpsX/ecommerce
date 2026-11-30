import type { ParentCandidate } from '../api/categories'
import { useCategoryParentSearch } from '../hooks/useCategoryParentSearch'
import { SearchableSelect } from '@/shared/components/forms/SearchableSelect'
import { Button } from '@/shared/components/ui/button'
import { type Ref, type RefObject, useState } from 'react'
import { useTranslation } from 'react-i18next'

const rootParentValue = '__category_root__'

type CategoryParentPickerProps = {
  value: string
  categoryName: string
  onChange: (parentId: string) => void
  excludeCategoryId?: string | undefined
  allowRoot?: boolean | undefined
  label?: string | undefined
  selectedBreadcrumb?: string[] | undefined
  triggerRef?: Ref<HTMLButtonElement> | undefined
  error?: string | undefined
  portalContainer?: RefObject<HTMLDialogElement | null> | undefined
}

export function CategoryParentPicker({
  value,
  categoryName,
  onChange,
  excludeCategoryId,
  allowRoot = true,
  label,
  selectedBreadcrumb,
  triggerRef,
  error,
  portalContainer,
}: CategoryParentPickerProps) {
  const { t } = useTranslation('categories')
  const [search, setSearch] = useState('')
  const [open, setOpen] = useState(false)
  const [selectedCandidate, setSelectedCandidate] = useState<ParentCandidate>()
  const {
    result,
    failed: searchFailed,
    loading,
    settled,
    hasMore,
    loadMore,
  } = useCategoryParentSearch(search, excludeCategoryId, open)
  const candidates = result?.content ?? []
  const options = [
    ...(allowRoot ? [{ value: rootParentValue, label: t('fields.root') }] : []),
    ...candidates.map((candidate) => ({
      value: candidate.id,
      label: candidate.breadcrumb.join(' / '),
    })),
  ]
  const selectedOption =
    options.find((option) => option.value === (value || rootParentValue)) ??
    (value
      ? {
          value,
          label:
            selectedCandidate?.id === value
              ? selectedCandidate.breadcrumb.join(' / ')
              : (selectedBreadcrumb?.join(' / ') ?? value),
        }
      : options[0])
  const selectedPath =
    selectedCandidate?.id === value
      ? selectedCandidate.breadcrumb
      : selectedBreadcrumb

  return (
    <div className="grid gap-2">
      <SearchableSelect
        label={label ?? t('fields.parent')}
        placeholder={t('form.chooseParent')}
        searchLabel={t('fields.searchParent')}
        searchPlaceholder={t('fields.searchParentPlaceholder')}
        clearLabel={t('form.clearParentSearch')}
        options={options}
        selectedOption={selectedOption}
        inputValue={search}
        onInputValueChange={setSearch}
        onValueChange={(option) => {
          const candidate = candidates.find((item) => item.id === option?.value)
          if (candidate) setSelectedCandidate(candidate)
          onChange(
            option?.value === rootParentValue ? '' : (option?.value ?? ''),
          )
        }}
        open={open}
        onOpenChange={(nextOpen) => {
          setOpen(nextOpen)
          if (!nextOpen) setSearch('')
        }}
        triggerRef={triggerRef}
        portalContainer={portalContainer}
        invalid={Boolean(error)}
        describedBy={error ? 'category-parent-error' : undefined}
        loading={loading}
        loadingMessage={t('form.searchingParents')}
        errorMessage={searchFailed ? t('form.parentSearchFailed') : undefined}
        emptyMessage={t('form.noParentsFound')}
        showEmpty={settled && !searchFailed && candidates.length === 0}
        footer={
          hasMore ? (
            <Button
              type="button"
              variant="outline"
              disabled={loading}
              onClick={() => void loadMore()}
            >
              {t('form.moreParents')}
            </Button>
          ) : undefined
        }
      />
      {allowRoot && (
        <span className="flex items-center justify-between gap-3 text-xs font-normal text-muted-foreground">
          {selectedPath?.length
            ? t('form.parentPreview', {
                path: selectedPath.join(' / '),
                name: categoryName || t('form.newCategory'),
              })
            : t('form.rootPreview', {
                name: categoryName || t('form.newCategory'),
              })}
        </span>
      )}
      {error && (
        <span
          id="category-parent-error"
          className="text-[0.8125rem] text-destructive"
          role="alert"
        >
          {error}
        </span>
      )}
    </div>
  )
}
