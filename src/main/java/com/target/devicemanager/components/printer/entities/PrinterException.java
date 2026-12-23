package com.target.devicemanager.components.printer.entities;

import com.target.devicemanager.common.entities.DeviceError;
import com.target.devicemanager.common.entities.DeviceException;
import jpos.JposConst;
import jpos.JposException;
import jpos.POSPrinterConst;

import java.util.Map;

public class PrinterException extends DeviceException {
    private static final long serialVersionUID = 1L;

    private static final int NCR_EPTR_RPM_MECH_ERROR = 10156;
    private static final int NCR_EPTR_RPM_PAPER_JAM = 10157;
    private static final int NCR_EPTR_PRINT_HEAD_FAILURE = 10159;
    private static final int NCR_EPTR_QR_ERRLVL_NOTVALID = 10180;
    private static final int NCR_EPTR_QR_INVALID_BARCODE_DATA = 10181;
    private static final int NCR_EPTR_QR_TOO_MANY_CHARACTERS = 10182;

    // Extended codes are specific to their primary code and take precedence over generic mappings.
    private static final Map<Integer, Map<Integer, DeviceError>> extendedErrorCodeMap = Map.of(
            JposConst.JPOS_E_ILLEGAL, Map.of(
                    NCR_EPTR_QR_ERRLVL_NOTVALID, PrinterError.INVALID_FORMAT,
                    NCR_EPTR_QR_INVALID_BARCODE_DATA, PrinterError.INVALID_FORMAT,
                    NCR_EPTR_QR_TOO_MANY_CHARACTERS, PrinterError.INVALID_FORMAT),
            JposConst.JPOS_E_FAILURE, Map.of(
                    NCR_EPTR_RPM_MECH_ERROR, PrinterError.PAPER_JAM,
                    NCR_EPTR_RPM_PAPER_JAM, PrinterError.PAPER_JAM,
                    NCR_EPTR_PRINT_HEAD_FAILURE, PrinterError.PRINT_HEAD_FAILURE),
            JposConst.JPOS_E_EXTENDED, Map.of(
                    POSPrinterConst.JPOS_EPTR_COVER_OPEN, PrinterError.COVER_OPEN,
                    POSPrinterConst.JPOS_EPTR_REC_EMPTY, PrinterError.OUT_OF_PAPER,
                    POSPrinterConst.JPOS_EPTR_SLP_EMPTY, PrinterError.INSERT_CHECK,
                    POSPrinterConst.JPOS_EPTR_SLP_FORM, PrinterError.REMOVE_CHECK,
                    POSPrinterConst.JPOS_EPTR_TOOBIG, PrinterError.INVALID_FORMAT,
                    POSPrinterConst.JPOS_EPTR_BADFORMAT, PrinterError.INVALID_FORMAT));

    public PrinterException(DeviceError deviceError) {
        super(deviceError);
    }

    public PrinterException(JposException originalException) {

        causedBy = originalException;
        errorCodeMap.put(POSPrinterConst.PTR_SUE_COVER_OPEN, PrinterError.COVER_OPEN);
        errorCodeMap.put(POSPrinterConst.JPOS_EPTR_COVER_OPEN, PrinterError.COVER_OPEN);
        errorCodeMap.put(POSPrinterConst.JPOS_EPTR_REC_EMPTY, PrinterError.OUT_OF_PAPER);
        errorCodeMap.put(POSPrinterConst.PTR_SUE_REC_EMPTY, PrinterError.OUT_OF_PAPER);
        errorCodeMap.put(JposConst.JPOS_E_ILLEGAL, PrinterError.ILLEGAL_OPERATION);
        errorCodeMap.put(JposConst.JPOS_E_TIMEOUT, PrinterError.PRINTER_TIME_OUT);

        int errorCode = originalException.getErrorCode();
        int extendedCode = originalException.getErrorCodeExtended();
        super.deviceError = extendedErrorCodeMap.getOrDefault(errorCode, Map.of()).getOrDefault(extendedCode,
                errorCodeMap.getOrDefault(errorCode,
                        errorCodeMap.getOrDefault(extendedCode, DeviceError.UNEXPECTED_ERROR)));
    }
}
