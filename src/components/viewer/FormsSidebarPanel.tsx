import { useEffect, useState } from 'react';
import { Check, Download, Plus, RotateCcw, Sparkles } from 'lucide-react';
import {
  addAcroFormFields,
  fillAcroFormFields,
  readAcroFormFields,
  type AcroFieldInfo,
} from '../../engine/pdfOperations';
import { downloadBlob } from '../../engine/storage';
import type { AutofillProfile } from '../../types/workspace';

interface FormsSidebarPanelProps {
  pdfBytes: Uint8Array;
  currentPage: number;
  autofillProfile: AutofillProfile;
  onBytesUpdated: (nextBytes: Uint8Array, message: string) => void;
}

export function FormsSidebarPanel({
  pdfBytes,
  currentPage,
  autofillProfile,
  onBytesUpdated,
}: FormsSidebarPanelProps) {
  const [fields, setFields] = useState<AcroFieldInfo[]>([]);
  const [values, setValues] = useState<Record<string, string | boolean>>({});
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);

  // New form field creator state
  const [newFieldName, setNewFieldName] = useState('');
  const [newFieldType, setNewFieldType] = useState<'text' | 'checkbox' | 'dropdown'>('text');

  useEffect(() => {
    let active = true;
    setLoading(true);
    readAcroFormFields(pdfBytes)
      .then((found) => {
        if (!active) return;
        setFields(found);
        const initial: Record<string, string | boolean> = {};
        for (const f of found) initial[f.name] = f.value;
        setValues(initial);
      })
      .catch(() => {
        if (active) setFields([]);
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [pdfBytes]);

  const handleAutofill = () => {
    const next = { ...values };
    for (const f of fields) {
      const lower = f.name.toLowerCase();
      if (f.type === 'text') {
        if (lower.includes('name')) next[f.name] = autofillProfile.fullName;
        else if (lower.includes('email')) next[f.name] = autofillProfile.email;
        else if (lower.includes('org') || lower.includes('company')) next[f.name] = autofillProfile.organization;
        else if (lower.includes('phone')) next[f.name] = autofillProfile.phone;
        else if (lower.includes('date')) next[f.name] = new Date().toISOString().slice(0, 10);
      }
    }
    setValues(next);
  };

  const handleApply = async (flatten: boolean) => {
    setSaving(true);
    try {
      const updated = await fillAcroFormFields(pdfBytes, values, flatten);
      onBytesUpdated(
        updated,
        flatten ? 'Form fields saved and flattened permanently.' : 'Form field values saved into PDF.'
      );
    } finally {
      setSaving(false);
    }
  };

  const handleAddField = async () => {
    const cleanName = newFieldName.trim().replace(/\s+/g, '_') || `field_${Date.now().toString().slice(-4)}`;
    setSaving(true);
    try {
      const updated = await addAcroFormFields(pdfBytes, [
        {
          name: cleanName,
          type: newFieldType,
          page: currentPage,
          x: 0.1,
          y: 0.78,
          width: newFieldType === 'checkbox' ? 0.04 : 0.42,
          height: newFieldType === 'checkbox' ? 0.03 : 0.04,
          defaultValue: '',
        },
      ]);
      setNewFieldName('');
      onBytesUpdated(updated, `Added ${newFieldType} form field "${cleanName}" on page ${currentPage}.`);
    } finally {
      setSaving(false);
    }
  };

  const handleExportJson = () => {
    const blob = new Blob([JSON.stringify(values, null, 2)], { type: 'application/json' });
    downloadBlob(blob, 'form-data.json');
  };

  return (
    <div className="p-4 space-y-5">
      <div className="flex items-center justify-between gap-2">
        <div>
          <h3 className="font-display font-semibold text-sm">Interactive AcroForms</h3>
          <p className="text-xs text-[var(--ink-muted)] tabular-nums">
            {fields.length} detected field{fields.length === 1 ? '' : 's'}
          </p>
        </div>
        {fields.length > 0 && (
          <button
            type="button"
            onClick={handleAutofill}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-[var(--accent-soft)] text-[var(--accent)] text-xs font-semibold min-h-[34px]"
          >
            <Sparkles className="w-3.5 h-3.5" />
            Autofill
          </button>
        )}
      </div>

      {loading ? (
        <div className="space-y-2.5">
          {[1, 2, 3].map((n) => (
            <div key={n} className="h-10 rounded-lg bg-[var(--surface-elevated)] animate-pulse" />
          ))}
        </div>
      ) : fields.length === 0 ? (
        <div className="p-4 rounded-xl border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-xs text-[var(--ink-secondary)]">
          No interactive AcroForm fields detected in this PDF yet. Add fields below to turn this document into a fillable form.
        </div>
      ) : (
        <div className="space-y-3">
          {fields.map((field) => (
            <div key={field.name} className="space-y-1">
              <label
                htmlFor={`acro-${field.name}`}
                className="text-xs font-medium text-[var(--ink-secondary)] capitalize block"
              >
                {field.name.replace(/_/g, ' ')}
              </label>
              {field.type === 'checkbox' ? (
                <label className="inline-flex items-center gap-2 text-xs cursor-pointer">
                  <input
                    id={`acro-${field.name}`}
                    type="checkbox"
                    checked={Boolean(values[field.name])}
                    onChange={(e) => setValues((v) => ({ ...v, [field.name]: e.target.checked }))}
                    className="w-4 h-4 accent-[var(--accent)]"
                  />
                  Checked
                </label>
              ) : field.type === 'dropdown' || field.type === 'radio' ? (
                <select
                  id={`acro-${field.name}`}
                  value={String(values[field.name] ?? '')}
                  onChange={(e) => setValues((v) => ({ ...v, [field.name]: e.target.value }))}
                  className="w-full h-9 px-2.5 rounded-lg border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-xs"
                >
                  {(field.options ?? []).map((opt) => (
                    <option key={opt} value={opt}>
                      {opt}
                    </option>
                  ))}
                </select>
              ) : (
                <input
                  id={`acro-${field.name}`}
                  type="text"
                  value={String(values[field.name] ?? '')}
                  onChange={(e) => setValues((v) => ({ ...v, [field.name]: e.target.value }))}
                  className="w-full h-9 px-2.5 rounded-lg border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-xs"
                />
              )}
            </div>
          ))}

          <div className="pt-2 flex flex-wrap gap-2">
            <button
              type="button"
              disabled={saving}
              onClick={() => handleApply(false)}
              className="flex-1 inline-flex items-center justify-center gap-1.5 px-3 py-2 rounded-xl bg-[var(--accent)] text-[var(--accent-ink)] text-xs font-semibold min-h-[38px]"
            >
              <Check className="w-3.5 h-3.5" />
              Save Values
            </button>
            <button
              type="button"
              disabled={saving}
              onClick={() => handleApply(true)}
              className="px-3 py-2 rounded-xl border border-[var(--border-hairline)] text-xs font-medium min-h-[38px]"
            >
              Flatten
            </button>
          </div>
          <div className="flex items-center justify-between pt-1">
            <button
              type="button"
              onClick={() => {
                const cleared: Record<string, string | boolean> = {};
                for (const f of fields) cleared[f.name] = f.type === 'checkbox' ? false : '';
                setValues(cleared);
              }}
              className="inline-flex items-center gap-1 text-xs text-[var(--ink-muted)] hover:text-[var(--ink-primary)]"
            >
              <RotateCcw className="w-3 h-3" />
              Reset Form
            </button>
            <button
              type="button"
              onClick={handleExportJson}
              className="inline-flex items-center gap-1 text-xs font-medium text-[var(--accent)] hover:underline"
            >
              <Download className="w-3 h-3" />
              Export JSON
            </button>
          </div>
        </div>
      )}

      {/* Create New AcroForm Field */}
      <div className="pt-4 border-t border-[var(--border-hairline)] space-y-2.5">
        <h4 className="font-display font-semibold text-xs text-[var(--ink-secondary)]">
          Add Form Field to Page {currentPage}
        </h4>
        <input
          type="text"
          value={newFieldName}
          onChange={(e) => setNewFieldName(e.target.value)}
          placeholder="Field name (e.g. signer_title)"
          className="w-full h-9 px-2.5 rounded-lg border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-xs"
        />
        <div className="flex gap-2">
          <select
            aria-label="New form field type"
            value={newFieldType}
            onChange={(e) => setNewFieldType(e.target.value as 'text' | 'checkbox' | 'dropdown')}
            className="flex-1 h-9 px-2.5 rounded-lg border border-[var(--border-hairline)] bg-[var(--surface-canvas)] text-xs"
          >
            <option value="text">Text Input</option>
            <option value="checkbox">Checkbox</option>
            <option value="dropdown">Dropdown</option>
          </select>
          <button
            type="button"
            disabled={saving}
            onClick={handleAddField}
            className="inline-flex items-center gap-1 px-3 py-2 rounded-lg border border-[var(--border-hairline)] hover:bg-[var(--surface-elevated)] text-xs font-semibold min-h-[36px]"
          >
            <Plus className="w-3.5 h-3.5" />
            Add
          </button>
        </div>
      </div>
    </div>
  );
}
