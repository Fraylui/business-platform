"use client";

import { ArrowLeft, Check, ChevronDown } from "lucide-react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useMemo, useState, type FormEvent } from "react";
import { filterCategories, groupCategories } from "@/domain/categories";
import { api, ApiError, errorMessage, type BusinessCategory } from "@/lib/api";
import { AuthShell } from "./auth-shell";
import { Field, FormError, PasswordField, PhoneField, SubmitButton } from "./fields";

const DISTRICTS = [
  { code: "050101", name: "Ayacucho" },
  { code: "050116", name: "Andrés Avelino Cáceres" },
  { code: "050104", name: "Carmen Alto" },
  { code: "050115", name: "Jesús Nazareno" },
  { code: "050110", name: "San Juan Bautista" },
  { code: "050102", name: "Acocro" },
  { code: "050103", name: "Acos Vinchos" },
  { code: "050105", name: "Chiara" },
  { code: "050106", name: "Ocros" },
  { code: "050107", name: "Pacaycasa" },
  { code: "050108", name: "Quinua" },
  { code: "050109", name: "San José de Ticllas" },
  { code: "050111", name: "Santiago de Pischa" },
  { code: "050112", name: "Socos" },
  { code: "050113", name: "Tambillo" },
  { code: "050114", name: "Vinchos" },
];

const STEPS = ["Tu negocio", "Qué vendes", "Tus datos"];

export function RegisterForm() {
  const router = useRouter();
  const [step, setStep] = useState(0);
  const [tradeName, setTradeName] = useState("");
  const [districtCode, setDistrictCode] = useState("");
  const [categories, setCategories] = useState<BusinessCategory[] | null>(null);
  const [categoriesFailed, setCategoriesFailed] = useState(false);
  const [categoriesAttempt, setCategoriesAttempt] = useState(0);
  const [categorySearch, setCategorySearch] = useState("");
  const [toggledGroups, setToggledGroups] = useState<string[]>([]);
  const [categoryCodes, setCategoryCodes] = useState<string[]>([]);
  const [otherActivity, setOtherActivity] = useState("");
  const [firstNames, setFirstNames] = useState("");
  const [paternalSurname, setPaternalSurname] = useState("");
  const [maternalSurname, setMaternalSurname] = useState("");
  const [phone, setPhone] = useState("");
  const [password, setPassword] = useState("");
  const [email, setEmail] = useState("");
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    let active = true;
    api
      .businessCategories()
      .then((list) => {
        if (active) setCategories(list);
      })
      .catch(() => {
        if (active) setCategoriesFailed(true);
      });
    return () => {
      active = false;
    };
  }, [categoriesAttempt]);

  const visibleGroups = useMemo(
    () => groupCategories(filterCategories(categories ?? [], categorySearch)),
    [categories, categorySearch],
  );

  const validate = (): Record<string, string> => {
    const found: Record<string, string> = {};
    if (step === 0) {
      if (!tradeName.trim()) found.tradeName = "Escribe el nombre de tu negocio.";
      if (!districtCode) found.districtCode = "Elige tu distrito.";
    }
    if (step === 1 && categoryCodes.length === 0 && !otherActivity.trim()) found.categories = "Marca una opción o escribe a qué te dedicas.";
    if (step === 2) {
      if (!firstNames.trim()) found.firstNames = "Escribe tus nombres.";
      if (!paternalSurname.trim()) found.paternalSurname = "Escribe tu apellido paterno.";
      if (!maternalSurname.trim()) found.maternalSurname = "Escribe tu apellido materno.";
      if (!/^9\d{8}$/.test(phone)) found.phone = "Escribe tu celular de 9 dígitos.";
      if ([...password].length < 12) found.password = "Usa al menos 12 caracteres.";
      if (email.trim() && !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email.trim())) found.email = "Revisa tu correo.";
    }
    return found;
  };

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    const found = validate();
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    if (step < STEPS.length - 1) {
      setStep(step + 1);
      return;
    }

    setBusy(true);
    setFormError(null);
    try {
      await api.registerBusiness({
        tradeName: tradeName.trim(),
        districtCode,
        categoryCodes,
        otherActivity: otherActivity.trim() || undefined,
        ownerFirstNames: firstNames.trim(),
        ownerPaternalSurname: paternalSurname.trim(),
        ownerMaternalSurname: maternalSurname.trim(),
        phone,
        password,
        email: email.trim() || undefined,
      });
      router.replace("/inicio");
    } catch (failure) {
      if (failure instanceof ApiError && failure.code === "WEAK_PASSWORD") setErrors({ password: failure.message });
      else if (failure instanceof ApiError && failure.code === "PHONE_ALREADY_REGISTERED") setErrors({ phone: failure.message });
      else setFormError(errorMessage(failure));
      setBusy(false);
    }
  };

  const toggleGroup = (group: string) =>
    setToggledGroups((current) => (current.includes(group) ? current.filter((item) => item !== group) : [...current, group]));

  const toggleCategory = (code: string) =>
    setCategoryCodes((current) => (current.includes(code) ? current.filter((item) => item !== code) : [...current, code]));

  return (
    <AuthShell
      sign="Registra tu negocio"
      lead="Tres pasos y tu mostrador queda listo. Lo demás lo completas cuando quieras."
      ticketLabel={`PASO ${step + 1} DE ${STEPS.length} · ${STEPS[step].toUpperCase()}`}
      progress={{ step, total: STEPS.length }}
      footer={
        <p className="text-ink-mid">
          ¿Ya tienes cuenta?{" "}
          <Link href="/ingresar" className="inline-block py-3 font-semibold text-ink underline underline-offset-4">
            Ingresa
          </Link>
        </p>
      }
    >
      <form onSubmit={submit} className="space-y-4" noValidate>
        {step === 0 && (
          <>
            <Field
              label="Nombre de tu negocio"
              value={tradeName}
              onChange={(event) => setTradeName(event.target.value)}
              autoComplete="organization"
              maxLength={120}
              error={errors.tradeName}
            />
            <div>
              <label htmlFor="district" className="block text-sm font-semibold">
                Distrito
              </label>
              <select
                id="district"
                value={districtCode}
                onChange={(event) => setDistrictCode(event.target.value)}
                aria-invalid={Boolean(errors.districtCode)}
                className="mt-1 h-13 w-full rounded-lg border border-paper-rule bg-paper-well/45 px-3 text-[1.0625rem] text-paper-ink outline-none focus:border-paper-notebook"
              >
                <option value="">Elige tu distrito</option>
                {DISTRICTS.map((district) => (
                  <option key={district.code} value={district.code}>
                    {district.name}
                  </option>
                ))}
              </select>
              {errors.districtCode && <p className="mt-1 text-sm font-semibold text-danger">{errors.districtCode}</p>}
            </div>
          </>
        )}

        {step === 1 && (
          <fieldset className="space-y-4">
            <legend className="text-sm font-semibold">Marca todo lo que hace tu negocio</legend>
            <Field
              label="Busca tu rubro"
              type="search"
              value={categorySearch}
              onChange={(event) => setCategorySearch(event.target.value)}
              onKeyDown={(event) => {
                if (event.key === "Enter") event.preventDefault();
              }}
              placeholder="Ejemplo: medicinas, zapatos, cortes"
              maxLength={60}
            />
            {!categories && !categoriesFailed && <p role="status" className="text-sm text-paper-ink-soft">Cargando rubros…</p>}
            {categoriesFailed && (
              <p role="alert" className="text-sm text-paper-ink">
                No pudimos cargar la lista.{" "}
                <button
                  type="button"
                  onClick={() => {
                    setCategoriesFailed(false);
                    setCategoriesAttempt((attempt) => attempt + 1);
                  }}
                  className="inline-block py-2 font-semibold underline underline-offset-4"
                >
                  Intentar otra vez
                </button>
              </p>
            )}
            {categories && visibleGroups.length === 0 && (
              <p role="status" className="text-sm text-paper-ink-soft">No encontramos ese rubro. Escríbelo aquí abajo.</p>
            )}
            {visibleGroups.length > 0 && (
              <div className="border-t border-paper-rule">
                {visibleGroups.map(({ group, categories: members }, index) => {
                  const open = categorySearch.trim() !== "" || (index === 0) !== toggledGroups.includes(group);
                  const marked = members.filter((category) => categoryCodes.includes(category.code)).length;
                  return (
                    <div key={group} className="border-b border-paper-rule">
                      <button
                        type="button"
                        aria-expanded={open}
                        onClick={() => toggleGroup(group)}
                        className="flex min-h-12 w-full items-center justify-between gap-3 text-left font-semibold"
                      >
                        {group}
                        <span className="flex shrink-0 items-center gap-2 text-sm font-semibold text-paper-ink-soft">
                          {marked > 0 && `${marked} ${marked === 1 ? "marcado" : "marcados"}`}
                          <ChevronDown className={`size-4 transition-transform ${open ? "rotate-180" : ""}`} aria-hidden />
                        </span>
                      </button>
                      {open && (
                        <div className="flex flex-wrap gap-2 pb-3">
                          {members.map((category) => {
                            const selected = categoryCodes.includes(category.code);
                            return (
                              <button
                                key={category.code}
                                type="button"
                                aria-pressed={selected}
                                onClick={() => toggleCategory(category.code)}
                                className={`inline-flex min-h-11 items-center gap-1 rounded-lg border px-2.5 text-left text-[0.9375rem] leading-tight font-semibold transition-colors ${
                                  selected ? "border-paper-ink bg-paper-ink text-paper" : "border-paper-rule hover:border-paper-ink"
                                }`}
                              >
                                {selected && <Check className="size-4 shrink-0" aria-hidden />}
                                {category.name}
                              </button>
                            );
                          })}
                        </div>
                      )}
                    </div>
                  );
                })}
              </div>
            )}
            <Field
              label="¿No aparece? Escribe a qué te dedicas"
              value={otherActivity}
              onChange={(event) => setOtherActivity(event.target.value)}
              maxLength={80}
            />
            {errors.categories && <p className="text-sm font-semibold text-danger">{errors.categories}</p>}
          </fieldset>
        )}

        {step === 2 && (
          <>
            <Field label="Nombres" value={firstNames} onChange={(event) => setFirstNames(event.target.value)} autoComplete="given-name" maxLength={80} error={errors.firstNames} />
            <div className="grid gap-4 sm:grid-cols-2">
              <Field label="Apellido paterno" value={paternalSurname} onChange={(event) => setPaternalSurname(event.target.value)} autoComplete="family-name" maxLength={60} error={errors.paternalSurname} />
              <Field label="Apellido materno" value={maternalSurname} onChange={(event) => setMaternalSurname(event.target.value)} autoComplete="additional-name" maxLength={60} error={errors.maternalSurname} />
            </div>
            <PhoneField value={phone} onChange={setPhone} error={errors.phone} />
            <PasswordField
              label="Contraseña"
              value={password}
              onChange={setPassword}
              autoComplete="new-password"
              hint="Mínimo 12 caracteres. Puede ser una frase."
              error={errors.password}
            />
            <Field
              label="Correo (opcional)"
              type="email"
              inputMode="email"
              value={email}
              onChange={(event) => setEmail(event.target.value)}
              autoComplete="email"
              maxLength={254}
              hint="Te servirá para recuperar tu contraseña."
              error={errors.email}
            />
          </>
        )}

        <FormError message={formError} />
        <SubmitButton busy={busy} busyLabel="Preparando">
          {step === STEPS.length - 1 ? "Crear mi negocio" : "Continuar"}
        </SubmitButton>
        {step > 0 && (
          <button
            type="button"
            onClick={() => {
              setErrors({});
              setStep(step - 1);
            }}
            className="mx-auto flex h-11 items-center gap-1.5 font-semibold text-paper-ink-soft hover:text-paper-ink"
          >
            <ArrowLeft className="size-4" aria-hidden />
            Volver
          </button>
        )}
      </form>
    </AuthShell>
  );
}
