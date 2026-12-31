import { ArrowLeft, Plus, Trash2 } from 'lucide-react'
import { useState } from 'react'
import { useNavigate } from 'react-router'
import { PICKABLE_COLORS, PICKABLE_ICONS, categoryName, cssColor, type Category } from '../../core/categories'
import { can, categories } from '../../core/models'
import { useApp, useBook } from '../../state/app'
import { CATEGORY_ICONS, CategoryIcon, Confirm, SectionTitle, Sheet } from '../components/ui'
import { t } from '../../core/i18n'

export default function Categories() {
  const { uid, saveCustomCategory, deleteCustomCategory } = useApp()
  const b = useBook()
  const nav = useNavigate()
  const [editing, setEditing] = useState<Category | 'new' | null>(null)
  const [del, setDel] = useState<Category | null>(null)
  const canEdit = can(b, uid, 'manageBook')
  const all = categories(b)

  const group = (title: string, list: Category[]) => (
    <>
      <SectionTitle>{title}</SectionTitle>
      <div className="card tight">
        {list.map((c) => (
          <div key={c.id} className="row static">
            <CategoryIcon c={c} size={38} />
            <b className="grow title">{categoryName(c)}</b>
            {c.custom ? (canEdit && (
              <>
                <button className="btn text sm" onClick={() => setEditing(c)}>{t('Edit')}</button>
                <button className="icon-btn" onClick={() => setDel(c)} aria-label={t('Delete {0}', c.name)}><Trash2 size={18} /></button>
              </>
            )) : <span className="hint">{t('Built-in')}</span>}
          </div>
        ))}
      </div>
    </>
  )

  return (
    <div className="page narrow">
      <header className="topbar">
        <button className="icon-btn" onClick={() => nav(-1)} aria-label={t('Back')}><ArrowLeft size={22} /></button>
        <h1>{t('Categories')}</h1>
        {canEdit && <button className="btn sm" onClick={() => setEditing('new')}><Plus size={16} />{t('New')}</button>}
      </header>
      {group(t('Expenses'), all.filter((c) => !c.forIncome))}
      {group(t('Income'), all.filter((c) => c.forIncome))}
      {editing && <CategorySheet initial={editing === 'new' ? null : editing} onSave={saveCustomCategory} onClose={() => setEditing(null)} />}
      {del && <Confirm title={t('Delete “{0}”?', del.name)} text={t('Past transactions in it will show as Other.')} confirm={t('Delete')} danger onConfirm={() => deleteCustomCategory(del)} onClose={() => setDel(null)} />}
    </div>
  )
}

function CategorySheet({ initial, onSave, onClose }: { initial: Category | null; onSave: (c: Category) => void; onClose: () => void }) {
  const [name, setName] = useState(initial?.name ?? '')
  const [icon, setIcon] = useState(initial?.icon ?? 'label')
  const [color, setColor] = useState(initial?.color ?? PICKABLE_COLORS[5])
  const [forIncome, setForIncome] = useState(initial?.forIncome ?? false)
  const preview: Category = { id: initial?.id ?? `custom_${crypto.randomUUID().slice(0, 8)}`, name: name.trim(), icon, color, forIncome, custom: true }
  return (
    <Sheet title={initial ? t('Edit category') : t('New category')} onClose={onClose} icon={<CategoryIcon c={preview} size={44} />}>
      <form className="stack" style={{ gap: 16 }} onSubmit={(e) => { e.preventDefault(); if (preview.name) { onSave(preview); onClose() } }}>
        <label className="field"><span>{t('Name')}</span><input className="input" value={name} onChange={(e) => setName(e.target.value)} maxLength={30} required /></label>
        <div className="segmented">
          <button type="button" className={!forIncome ? 'on' : ''} onClick={() => setForIncome(false)}>{t('Expense')}</button>
          <button type="button" className={forIncome ? 'on' : ''} onClick={() => setForIncome(true)}>{t('Income')}</button>
        </div>
        <div className="field"><span>{t('Icon')}</span>
          <div className="emoji-grid">
            {PICKABLE_ICONS.map((k) => {
              const I = CATEGORY_ICONS[k]
              return <button type="button" key={k} className={icon === k ? 'on' : ''} onClick={() => setIcon(k)} aria-label={k} aria-pressed={icon === k}><I size={20} /></button>
            })}
          </div>
        </div>
        <div className="field"><span>{t('Color')}</span>
          <div className="hstack wrap">
            {PICKABLE_COLORS.map((c) => <button type="button" key={c} className={`color-dot${color === c ? ' on' : ''}`} style={{ background: cssColor(c) }} onClick={() => setColor(c)} aria-label={t('Color {0}', cssColor(c))} aria-pressed={color === c} />)}
          </div>
        </div>
        <button className="btn block" type="submit" disabled={!preview.name}>{t('Save')}</button>
      </form>
    </Sheet>
  )
}
