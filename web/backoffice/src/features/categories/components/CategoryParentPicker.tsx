import { useCategoryParentSearch } from '../hooks/useCategoryParentSearch'
import { categoryBreadcrumb } from '../model/categoryTree'
import type { TreeNode } from '@/shared/api/generated/model'
import { SearchableSelect } from '@/shared/components/forms/SearchableSelect'
import { type Ref, type RefObject, useState } from 'react'
import { useTranslation } from 'react-i18next'

const rootParentValue = '__category_root__'

type CategoryParentPickerProps = {
  nodes: TreeNode[]
  maxDepth?: number | undefined
  value: string
  categoryName: string
  onChange: (parentId: string) => void
  triggerRef?: Ref<HTMLButtonElement> | undefined
  error?: string | undefined
  portalContainer?: RefObject<HTMLDialogElement | null> | undefined
}

export function CategoryParentPicker({
  nodes,
  maxDepth,
  value,
  categoryName,
  onChange,
  triggerRef,
  error,
  portalContainer,
}: CategoryParentPickerProps) {
  const { t } = useTranslation('categories')
  const [search, setSearch] = useState('')
  const [open, setOpen] = useState(false)
  const {
    result: searchResult,
    failed: searchFailed,
    loading,
    settled,
  } = useCategoryParentSearch(search)
  const candidates = maxDepth
    ? nodes.filter((node) => node.depth < maxDepth)
    : []
  const options = [
    { value: rootParentValue, label: t('fields.root') },
    ...candidates.map((node) => ({
      value: node.category.id,
      label: categoryBreadcrumb(nodes, node.category.id).join(' / '),
    })),
  ]
  const query = search.trim().toLocaleLowerCase()
  const currentSearchResult =
    searchResult?.query === query ? searchResult : undefined
  const filteredOptions = query
    ? options.filter((option) => {
        if (option.label.toLocaleLowerCase().includes(query)) return true

        return currentSearchResult?.ids.has(option.value) ?? false
      })
    : options
  const visibleOptions =
    query && !settled
      ? options.filter(
          (option) =>
            searchResult?.ids.has(option.value) ||
            option.label
              .toLocaleLowerCase()
              .includes(searchResult?.query ?? ''),
        )
      : filteredOptions
  const selectedOption =
    options.find((option) => option.value === (value || rootParentValue)) ??
    options[0]
  const selectedParent = nodes.find((node) => node.category.id === value)

  return (
    <div className="grid gap-2">
      <SearchableSelect
        label={t('fields.parent')}
        placeholder={t('fields.root')}
        searchLabel={t('fields.searchParent')}
        searchPlaceholder={t('fields.searchParentPlaceholder')}
        clearLabel={t('form.clearParentSearch')}
        options={visibleOptions}
        selectedOption={selectedOption}
        inputValue={search}
        onInputValueChange={setSearch}
        onValueChange={(option) =>
          onChange(
            option?.value === rootParentValue ? '' : (option?.value ?? ''),
          )
        }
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
        errorMessage={
          searchFailed === query ? t('form.parentSearchFailed') : undefined
        }
        emptyMessage={t('form.noParentsFound')}
        showEmpty={
          Boolean(query) &&
          settled &&
          searchFailed !== query &&
          visibleOptions.length === 0
        }
      />
      <span className="flex items-center justify-between gap-3 text-xs font-normal text-muted-foreground">
        {selectedParent
          ? t('form.parentPreview', {
              path: categoryBreadcrumb(nodes, selectedParent.category.id).join(
                ' / ',
              ),
              name: categoryName || t('form.newCategory'),
            })
          : t('form.rootPreview', {
              name: categoryName || t('form.newCategory'),
            })}
      </span>
      {error && (
        <span
          id="category-parent-error"
          className="text-[0.8125rem] text-destructive"
          role="alert"
        >
          {error}
        </span>
      )}
      {!maxDepth && (
        <span className="text-xs font-normal text-muted-foreground">
          {t('form.hierarchyUnavailable')}
        </span>
      )}
    </div>
  )
}
