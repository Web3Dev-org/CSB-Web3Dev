import React, { useEffect, useRef, useState } from "react";
import { useNavigate, useParams, useSearchParams } from "react-router";
import { Loader2 } from "lucide-react";

import {
  apiClient,
  ApiProblemError,
  unwrap,
  type AppSettings,
  type BookingDetail,
  type Equipment,
  type Facility,
  type PaymentDetail,
  type PaymentInitiateResponse,
} from "../api";
import { useAuth } from "../context/useAuth";
import { Options, type BookingOptionsData } from "../components/booking/Options";
import { Cost } from "../components/booking/Cost";
import { Terms } from "../components/booking/Terms";
import { Payment } from "../components/booking/Payment";
import { Confirm } from "../components/booking/Confirm";
import {  createBookingDraft,getBookingDraft,updateBookingDraft,} from "../api/bookingDrafts";

const WIZARD_STEPS = [
  { nr: 1, title: "1. Opțiuni" },
  { nr: 2, title: "2. Cost" },
  { nr: 3, title: "3. Termeni" },
  { nr: 4, title: "4. Plată" },
  { nr: 5, title: "5. Confirmare" },
];

export const BookingWizardPage: React.FC = () => {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const resumeDraftId = searchParams.get("draftId");

  const [draftId, setDraftId] = useState<number | null>(null);
  const [savingDraft, setSavingDraft] = useState(false);
  const draftSavingRef = useRef(false);
  const autoSaveTimerRef = useRef<
  ReturnType<typeof setTimeout> | null >(null);

  const pendingOptionsRef =
  useRef<BookingOptionsData | null>(null);
  const draftIdRef = useRef<number | null>(null);
  const [lastSavedAt, setLastSavedAt] = useState<string>("");
  const [draftError, setDraftError] = useState("");
  const [draftLoading, setDraftLoading] = useState(Boolean(resumeDraftId),);
  const { user } = useAuth();
  const { idFacilitate } = useParams<{ idFacilitate: string }>();
  const facilityId = Number(idFacilitate);

  const isValidFacilityId = Number.isInteger(facilityId) && facilityId > 0;

  const [facility, setFacility] = useState<Facility | null>(null);
  const [equipmentCatalog, setEquipmentCatalog] = useState<Equipment[]>([]);
  const [settings, setSettings] = useState<AppSettings | undefined>(undefined);
  const [loadingInit, setLoadingInit] = useState<boolean>(isValidFacilityId);
  const [initError, setInitError] = useState<string>("");

  const [currentStep, setCurrentStep] = useState<number>(1);
  const [maxStepReached, setMaxStepReached] = useState<number>(1);

  const [optionsData, setOptionsData] = useState<BookingOptionsData | null>(
    null,
  );
  const [createdBooking, setCreatedBooking] = useState<BookingDetail | null>(
    null,
  );
  const [completedPayment, setCompletedPayment] = useState<
    PaymentInitiateResponse | PaymentDetail | null
  >(null);

  useEffect(() => {
  return () => {
    if (autoSaveTimerRef.current !== null) {
      clearTimeout(autoSaveTimerRef.current);
    }
  };}, []);

  useEffect(() => {
    if (!isValidFacilityId) {
      return;
    }

    let cancelled = false;

    Promise.all([
      unwrap(apiClient.GET("/facilities")),
      unwrap(apiClient.GET("/app/equipment")),
      unwrap(apiClient.GET("/app/settings")),
    ])
      .then(([facilities, equipment, appSettings]) => {
        if (cancelled) return;
        const found = facilities.find((f) => f.id === facilityId) ?? null;
        setFacility(found);
        setEquipmentCatalog(equipment);
        setSettings(appSettings);
        setInitError("");
      })
      .catch((err: unknown) => {
        if (cancelled) return;
        setInitError(ApiProblemError.fromUnknown(err).message);
      })
      .finally(() => {
        if (!cancelled) {
          setLoadingInit(false);
        }
      });

    return () => {
      cancelled = true;
    };
  }, [facilityId, isValidFacilityId]);



  useEffect(() => {
    if (!resumeDraftId) {
      return;
    }

    let cancelled = false;

    getBookingDraft(Number(resumeDraftId))
      .then(async (draft) => {
        if (cancelled) return;

        if (draft.facilityId !== facilityId) {
          throw new Error(
            "Facilitatea rezervării nu corespunde.",
          );
        }

        if (draft.bookingId !== null) {
          const booking = await unwrap(
            apiClient.GET("/bookings/{id}", {
              params: {
                path: { id: draft.bookingId },
              },
            }),
          );

          if (cancelled) return;

          if (
            booking.status === "anulata" ||
            booking.status === "respinsa" ||
            booking.status === "finalizata"
          ) {
            throw new Error(
              "Această rezervare nu mai poate fi continuată.",
            );
          }

          setCreatedBooking(booking);
        } else if (draft.currentStep > 3) {
          throw new Error(
            "Rezervarea asociată nu a fost găsită.",
          );
        }

        const savedOptions = draft.formData
          ? JSON.parse(draft.formData)
          : null;

        if (draft.currentStep > 1 && !savedOptions) {
          throw new Error(
            "Datele rezervării sunt incomplete.",
          );
        }

        setDraftId(draft.id);
        draftIdRef.current = draft.id;

        setCurrentStep(draft.currentStep);
        setMaxStepReached(draft.maxStepReached);
        setOptionsData(savedOptions);
      })
      .catch((error: unknown) => {
        if (!cancelled) {
          setInitError(
            error instanceof Error
              ? error.message
              : "Rezervarea nu a putut fi încărcată.",
          );
        }
      })
      .finally(() => {
        if (!cancelled) {
          setDraftLoading(false);
        }
      });

    return () => {
      cancelled = true;
    };
  }, [resumeDraftId, facilityId]);




  const persistDraft = async (
    step: number,
    maxStep: number,
    data: BookingOptionsData | null,
  ): Promise<boolean> => {
    if (step > 3 || draftSavingRef.current) {
      return false;
    }

    draftSavingRef.current = true;
    setSavingDraft(true);
    setDraftError("");

    try {
      let id = draftIdRef.current ?? draftId;

      if (id === null) {
        const draft = await createBookingDraft(facilityId);

        id = draft.id;
        draftIdRef.current = id;
        setDraftId(id);
      }

      await updateBookingDraft(
        id,
        step,
        maxStep,
        data,
      );

      setLastSavedAt(
        new Date().toLocaleTimeString("ro-RO", {
          hour: "2-digit",
          minute: "2-digit",
          second: "2-digit",
        }),
      );

      return true;
    } catch (error: unknown) {
      setDraftError(
        error instanceof Error
          ? error.message
          : "Progresul nu a putut fi salvat.",
      );

      return false;
    } finally {
      draftSavingRef.current = false;
      setSavingDraft(false);
    }
  };


  const handleOptionsDraftChange = (
    data: BookingOptionsData,
  ): void => {
    pendingOptionsRef.current = data;
    setOptionsData(data);
    setMaxStepReached(1);

    if (autoSaveTimerRef.current !== null) {
      clearTimeout(autoSaveTimerRef.current);
    }

    const savePending = async (): Promise<void> => {
      if (draftSavingRef.current) {
        autoSaveTimerRef.current = setTimeout(
          () => void savePending(),
          300,
        );
        return;
      }

      autoSaveTimerRef.current = null;

      const pending = pendingOptionsRef.current;
      if (!pending) return;

      pendingOptionsRef.current = null;

      await persistDraft(1, 1, pending);
    };

    autoSaveTimerRef.current = setTimeout(
      () => void savePending(),
      700,
    );
  };



  const saveDraftAndExit = async (): Promise<void> => {
    if (autoSaveTimerRef.current !== null) {
      clearTimeout(autoSaveTimerRef.current);
      autoSaveTimerRef.current = null;
    }

    const data =
      pendingOptionsRef.current ?? optionsData;

    pendingOptionsRef.current = null;

    if (
      await persistDraft(
        currentStep,
        maxStepReached,
        data,
      )
    ) {
      navigate("/rezervarile-mele");
    }
  };


  const goToStep = (nextStep: number): void => {
    setCurrentStep(nextStep);
    setMaxStepReached((prev) => Math.max(prev, nextStep));
  };



  const goToDraftStep = async (
    nextStep: number,
    data: BookingOptionsData | null = optionsData,
  ): Promise<void> => {
    if (draftSavingRef.current) return;

    if (autoSaveTimerRef.current !== null) {
      clearTimeout(autoSaveTimerRef.current);
      autoSaveTimerRef.current = null;
    }

    pendingOptionsRef.current = null;

    const nextMaxStep = Math.max(
      maxStepReached,
      nextStep,
    );

    if (
      await persistDraft(nextStep, nextMaxStep, data)
    ) {
      setOptionsData(data);
      setCurrentStep(nextStep);
      setMaxStepReached(nextMaxStep);
    }
  };


  const handleHeaderStepClick = (
    stepNumber: number,
  ): void => {
    if (savingDraft || stepNumber === currentStep) {
      return;
    }

    if (createdBooking && stepNumber < 4) {
      return;
    }

    if (stepNumber <= maxStepReached) {
      if (stepNumber <= 3) {
        void goToDraftStep(stepNumber);
      } else {
        setCurrentStep(stepNumber);
      }
    }
  };


  if (loadingInit || draftLoading) {
    return (
      <div className="min-h-screen bg-slate-950 text-white p-10 flex items-center justify-center gap-2 text-sm text-slate-400">
        <Loader2 className="w-5 h-5 animate-spin text-sky-400" />
        Se pregătește formularul de rezervare...
      </div>
    );
  }

  if (initError) {
    return (
      <div className="min-h-screen bg-slate-950 text-white p-10 text-center space-y-4">
        <p className="text-sm text-rose-400">{initError}</p>
        <button
          type="button"
          onClick={() => navigate("/facilitati")}
          className="bg-sky-500 hover:bg-sky-600 px-5 py-2 rounded-lg text-sm font-medium cursor-pointer"
        >
          Înapoi la facilități
        </button>
      </div>
    );
  }

  if (!facility || !user) {
    return (
      <div className="min-h-screen bg-slate-950 text-white p-10 text-center">
        <h2 className="text-xl font-bold text-rose-400">
          Facilitatea nu a fost găsită!
        </h2>

        <button
          type="button"
          onClick={() => navigate("/facilitati")}
          className="mt-4 bg-sky-500 hover:bg-sky-600 px-5 py-2 rounded-lg cursor-pointer"
        >
          Înapoi la facilități
        </button>
      </div>
    );
  }

  return (
    <div className="min-h-screen bg-slate-950 text-white p-6 md:p-10 space-y-6">
      {/* Bara de pași */}
      <div className="flex items-center gap-2 overflow-x-auto pb-2 border-b border-slate-800">
        {WIZARD_STEPS.map((step) => {
          const isLockedAfterCreation = Boolean(createdBooking) && step.nr < 4;
          const isUnlocked =
            step.nr <= maxStepReached && !isLockedAfterCreation;
          const isActive = currentStep === step.nr;

          return (
            <button
              key={step.nr}
              type="button"
              disabled={!isUnlocked}
              onClick={() => handleHeaderStepClick(step.nr)}
              className={`px-4 py-1.5 rounded-lg text-xs font-semibold whitespace-nowrap transition-all ${
                isActive
                  ? "bg-sky-500 text-white shadow-md"
                  : isUnlocked
                    ? "bg-slate-800 text-sky-400 hover:bg-slate-700 cursor-pointer"
                    : "bg-slate-900 text-slate-600 border border-slate-800 cursor-not-allowed opacity-60"
              }`}
            >
              {step.title}
            </button>
          );
        })}
      </div>

      {/* Antet facilitate */}
      <div className="flex justify-between items-center">
        <div>
          <h1 className="text-2xl font-bold text-white">{facility.name}</h1>

          <p className="text-sm text-slate-400 mt-1">
            {facility.description ?? `ID facilitate: ${facility.id}`}
          </p>
        </div>

        <button
          type="button"
          onClick={() => navigate("/facilitati")}
          className="text-xs text-slate-400 hover:text-white underline cursor-pointer"
        >
          Înapoi la Facilități
        </button>
      </div>


      {currentStep <= 3 && (
        <div
          aria-live="polite"
          className="flex items-center gap-2 text-xs"
        >
          {savingDraft ? (
            <span className="text-sky-400">
              Se salvează progresul...
            </span>
          ) : lastSavedAt ? (
            <span className="text-emerald-400">
              ✓ Progres salvat automat la {lastSavedAt}
            </span>
          ) : (
            <span className="text-slate-400">
              Progresul se salvează la schimbarea pasului.
            </span>
          )}
        </div>
      )}


      {currentStep <= 3 && (
        <div className="bg-slate-900 border border-slate-700 rounded-xl p-4 flex flex-wrap items-center justify-between gap-4">
          <div>
            <p className="text-sm font-semibold text-white">
              Nu dorești să finalizezi acum?
            </p>

            <p className="text-xs text-slate-400 mt-1">
              Poți salva progresul și continua ulterior
              din pagina Rezervările mele.
            </p>
          </div>

          <button
            type="button"
            onClick={() => void saveDraftAndExit()}
            disabled={savingDraft}
            className="bg-blue-600 hover:bg-blue-700 disabled:opacity-50 text-white px-4 py-2 rounded-lg text-sm font-medium cursor-pointer"
          >
            {savingDraft
              ? "Se salvează..."
              : "Salvează și continuă mai târziu"}
          </button>

          {draftError && (
            <p className="w-full text-sm text-rose-400">
              {draftError}
            </p>
          )}
        </div>
      )}

      {currentStep === 1 && (
        <Options
          facility={facility}
          userStatusCode={user.statusCode}
          equipmentCatalog={equipmentCatalog}
          settings={settings}
          initialData={optionsData}
          onDraftChange={handleOptionsDraftChange}
          onNext={(data) => {
            void goToDraftStep(2, data);
          }}
        />
      )}

      {currentStep === 2 && optionsData && (
        <Cost
          options={optionsData}
          user={user}
          currency={settings?.currency}
          onNext={() => void goToDraftStep(3)}
          onBack={() => void goToDraftStep(1)}
        />
      )}

      {currentStep === 3 && optionsData && (
        <Terms
          options={optionsData}
          draftId={draftId}
          onBookingCreated={(booking) => {
            setCreatedBooking(booking);
            // Rezervările gratuite (ex. pista pentru studenți) nu au pas de plată.
            if (booking.totalAmount === 0) {
              setCompletedPayment(null);
              goToStep(5);
              return;
            }
            goToStep(4);
          }}
          onBack={() => void goToDraftStep(2)}
        />
      )}

      {currentStep === 4 && createdBooking && (
        <Payment
          booking={createdBooking}
          currency={settings?.currency}
          onCompleted={(payment) => {
            setCompletedPayment(payment);
            goToStep(5);
          }}
          onBack={() => navigate("/rezervarile-mele")}
        />
      )}

      {currentStep === 5 && createdBooking && (
        <Confirm
          booking={createdBooking}
          payment={completedPayment}
          reminderMinutes={user.reminderMinutes}
        />
      )}
    </div>
  );
};