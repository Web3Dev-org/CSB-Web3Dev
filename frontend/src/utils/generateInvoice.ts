
import { jsPDF } from "jspdf";
import type { BookingSummary } from "../api";

export function generateInvoice(
  booking: BookingSummary,
  currency: string = "RON",
  beneficiaryName: string = "Client demonstrativ",
): void {
  const doc = new jsPDF();

  const cleanText = (text: string) =>
    text.normalize("NFD").replace(/[\u0300-\u036f]/g, "");

  const invoiceNumber = `USV-${String(booking.id).padStart(6, "0")}`;

  const start = new Date(booking.startAt);
  const end = new Date(
    start.getTime() + booking.hoursCount * 60 * 60 * 1000,
  );

  const date = start.toLocaleDateString("ro-RO", {
    timeZone: "Europe/Bucharest",
  });

  const formatTime = (value: Date) =>
    value.toLocaleTimeString("ro-RO", {
      timeZone: "Europe/Bucharest",
      hour: "2-digit",
      minute: "2-digit",
    });

  // Antet
  doc.setFillColor(14, 165, 233);
  doc.rect(0, 0, 210, 40, "F");

  doc.setTextColor(255, 255, 255);
  doc.setFontSize(24);
  doc.text("FACTURA", 20, 18);

  doc.setFontSize(11);
  doc.text("USV Sports Booking", 20, 29);

  // Informatii factura
  doc.setTextColor(30, 41, 59);
  doc.setFontSize(12);

  doc.text(`Numar: ${invoiceNumber}`, 20, 55);
  doc.text(`Rezervare: #${booking.id}`, 20, 63);

  doc.text("Furnizor: USV Sports Booking", 20, 78);
  doc.text(`Beneficiar: ${cleanText(beneficiaryName)}`, 20, 86);

  // Detalii rezervare
  doc.setFillColor(241, 245, 249);
  doc.roundedRect(20, 100, 170, 55, 3, 3, "F");

  doc.setFontSize(14);
  doc.text("Detalii rezervare", 25, 112);

  doc.setFontSize(11);
  doc.text(
    `Facilitate: ${cleanText(booking.facilityName)}`,
    25, 124,
  );
  doc.text(`Data: ${date}`, 25, 132);
  doc.text(
    `Interval: ${formatTime(start)} - ${formatTime(end)}`,
    25, 140,
  );
  doc.text(`Durata: ${booking.hoursCount} ore`, 25, 148);

  // Total
  doc.setFillColor(14, 165, 233);
  doc.roundedRect(20, 170, 170, 22, 3, 3, "F");

  doc.setTextColor(255, 255, 255);
  doc.setFontSize(15);
  doc.text("TOTAL", 27, 184);

  doc.text(
    `${booking.totalAmount.toFixed(2)} ${currency}`,
    183, 184,
    { align: "right" },
  );

  // Mentiune obligatorie
  doc.setTextColor(100, 116, 139);
  doc.setFontSize(10);

  doc.text(
    "FACTURA SIMULATA - FARA VALOARE FISCALA",
    105, 220,
    { align: "center" },
  );

  doc.text(
    "Document generat in scop educational.",
    105, 227,
    { align: "center" },
  );

  doc.save(`Factura-${invoiceNumber}.pdf`);
}
