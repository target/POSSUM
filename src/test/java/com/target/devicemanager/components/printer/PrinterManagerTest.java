package com.target.devicemanager.components.printer;

import com.target.devicemanager.common.entities.DeviceError;
import com.target.devicemanager.common.entities.DeviceException;
import com.target.devicemanager.common.entities.DeviceHealth;
import com.target.devicemanager.common.entities.DeviceHealthResponse;
import com.target.devicemanager.components.printer.entities.PrinterContent;
import com.target.devicemanager.components.printer.entities.PrinterError;
import com.target.devicemanager.components.printer.entities.PrinterException;
import com.target.devicemanager.components.printer.entities.PrinterStationType;
import jpos.JposConst;
import jpos.JposException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.http.HttpStatus;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.locks.Lock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class PrinterManagerTest {

    private PrinterManager printerManager;
    private PrinterManager printerManagerCacheFuture;

    @Mock
    private PrinterDevice mockPrinterDevice;
    @Mock
    private Lock mockPrinterLock;
    @Mock
    private CacheManager mockCacheManager;
    @Mock
    private Future<Void> mockFuture;

    private final Cache testCache = new Cache() {
        final Map<Object, Object> cacheMap = new HashMap<>();

        @Override
        public String getName() {
            return "printerHealth";
        }

        @Override
        public Object getNativeCache() {
            return null;
        }

        @Override
        public ValueWrapper get(Object key) {
            if(cacheMap.containsKey(key)) {
                return () -> cacheMap.get(key);
            } else {
                return null;
            }
        }

        @Override
        public <T> T get(Object key, Class<T> type) {
            return null;
        }

        @Override
        public <T> T get(Object key, Callable<T> valueLoader) {
            return null;
        }

        @Override
        public void put(Object key, Object value) {
            cacheMap.put(key, value);
        }

        @Override
        public void evict(Object key) {

        }

        @Override
        public void clear() {

        }
    };

    @BeforeEach
    public void testInitialize() {
        printerManager = new PrinterManager(mockPrinterDevice, mockPrinterLock);
        printerManagerCacheFuture = new PrinterManager(mockPrinterDevice, mockPrinterLock, mockCacheManager, mockFuture, true);
    }

    @Test
    public void ctor_WhenPrinterDeviceAndLockAreNull_ThrowsException() {
        try {
            new PrinterManager(null, null);
        } catch (IllegalArgumentException iae) {
            assertEquals("printerDevice cannot be null", iae.getMessage());
            return;
        }

        fail("Expected Exception, but got none");
    }

    @Test
    public void ctor_WhenPrinterDeviceIsNull_ThrowsException() {
        try {
            new PrinterManager(null, mockPrinterLock);
        } catch (IllegalArgumentException iae) {
            assertEquals("printerDevice cannot be null", iae.getMessage());
            return;
        }

        fail("Expected Exception, but got none");
    }

    @Test
    public void ctor_WhenPrinterLockIsNull_ThrowsException() {
        try {
            new PrinterManager(mockPrinterDevice, null);
        } catch (IllegalArgumentException iae) {
            assertEquals("printerLock cannot be null", iae.getMessage());
            return;
        }

        fail("Expected Exception, but got none");
    }

    @Test
    public void ctor_WhenPrinterDeviceAndLockAreNotNull_DoesNotThrowException() {
        try {
            new PrinterManager(mockPrinterDevice, mockPrinterLock);
        } catch(Exception exception) {
            fail("Existing Device Argument should not result in an Exception");
        }
    }

    @Test
    public void connect_WhenLockSucceeds_Connects() {
        //arrange
        when(mockPrinterDevice.tryLock()).thenReturn(true);
        when(mockPrinterDevice.connect()).thenReturn(true);

        //act
        printerManager.connect();

        //assert
        verify(mockPrinterDevice).connect();
        verify(mockPrinterDevice).unlock();
    }

    @Test
    public void connect_WhenCalledAgain_StillConnects() {
        when(mockPrinterDevice.tryLock()).thenReturn(true);
        printerManager.connect();
        printerManager.connect();
        verify(mockPrinterDevice, times(2)).connect();
        verify(mockPrinterDevice, times(2)).unlock();
    }

    @Test
    public void getStatus_WhenCacheManagerIsNull_ReturnsCurrentHealth() {
        when(mockPrinterDevice.isConnected()).thenReturn(true);
        when(mockPrinterDevice.getDeviceName()).thenReturn("printer");
        assertEquals(DeviceHealth.READY, printerManager.getStatus().getHealthStatus());
    }

    @Test
    public void reconnect_WhenLockSucceeds_Reconnects() {
        //arrange
        when(mockPrinterDevice.tryLock()).thenReturn(true);
        when(mockPrinterDevice.connect()).thenReturn(true);

        //act
        try {
            printerManager.reconnectDevice();
        } catch (Exception deviceException) {
            fail("printerManager.connect() should not result in an Exception");
        }

        //assert
        verify(mockPrinterDevice).connect();
        verify(mockPrinterDevice).unlock();
    }

    @Test
    public void reconnect_WhenLockFails_DoesNotReonnect() {
        //arrange
        when(mockPrinterDevice.tryLock()).thenReturn(false);

        //act
        try {
            printerManager.reconnectDevice();
        } catch (DeviceException deviceException) {
            verify(mockPrinterDevice, never()).connect();
            verify(mockPrinterDevice, never()).unlock();
            assertEquals(DeviceError.DEVICE_BUSY, deviceException.getDeviceError());
            return;
        }

        //assert
        fail("Expected DEVICE_BUSY, but got none.");
    }

    @Test
    public void reconnect_WhenDeviceConnectFails_DoesNotReconnect() {
        //arrange
        when(mockPrinterDevice.tryLock()).thenReturn(true);
        when(mockPrinterDevice.connect()).thenReturn(false);

        //act
        try {
            printerManager.reconnectDevice();
        } catch (DeviceException deviceException) {
            assertEquals(DeviceError.DEVICE_OFFLINE, deviceException.getDeviceError());
            return;
        }

        //assert
        fail("Expected DEVICE_OFFLINE, but got none.");
    }

    @Test
    public void printReceipt_WhenLocked_ThrowsException() throws JposException, DeviceException {
        //arrange
        List<PrinterContent> testContents = new ArrayList<>();
        when(mockPrinterLock.tryLock()).thenReturn(false);

        //act
        try {
            printerManager.printReceipt(testContents);
        }

        //assert
        catch(PrinterException deviceException) {
            assertEquals(PrinterError.DEVICE_BUSY, deviceException.getDeviceError());
            verify(mockPrinterDevice, never()).printContent(any(), anyInt());
            return;
        }

        fail("Expected Exception, but got none");
    }

    @Test
    public void printReceipt_WhenUnlocked_CallsThroughDevice() throws JposException, DeviceException {
        //arrange
        List<PrinterContent> testContents = new ArrayList<>();
        when(mockPrinterLock.tryLock()).thenReturn(true);

        //act
        try {
            printerManager.printReceipt(testContents);
        }

        //assert
        catch(PrinterException deviceException) {
            fail("Unlocked should not result in exception");
        }

        verify(mockPrinterDevice).printContent(testContents, PrinterStationType.RECEIPT_PRINTER.getValue());
        verify(mockPrinterLock).unlock();
    }

    @Test
    public void printReceipt_WhenFutureThrowsTimeoutException() {
        // arrange
        List<PrinterContent> testContents = new ArrayList<>();
        when(mockPrinterLock.tryLock()).thenReturn(true);

        // Make the task block > PRINTER_TIMEOUT so PrinterManager times out.
        try {
            doAnswer(invocation -> {
                Thread.sleep((PrinterManager.getPrinterTimeoutValue() + 1L) * 1000L);
                return null;
            }).when(mockPrinterDevice).printContent(any(), anyInt());
        } catch (Exception e) {
            fail("Unexpected stubbing error: " + e);
        }

        // act/assert
        try {
            printerManager.printReceipt(testContents);
        } catch (PrinterException printerException) {
            assertEquals(PrinterError.PRINTER_TIME_OUT, printerException.getDeviceError());
            verify(mockPrinterLock).unlock();
            return;
        } catch (Exception other) {
            fail("Expected PrinterException(PRINTER_TIME_OUT), but got: " + other);
        }

        fail("Expected Exception, but got none");
    }

    @Test
    public void printReceipt_WhenFutureThrowsInterruptedException() {
        // arrange
        List<PrinterContent> testContents = new ArrayList<>();
        when(mockPrinterLock.tryLock()).thenReturn(true);

        // Force the worker to wait, then interrupt the calling thread while it awaits the Future.
        try {
            doAnswer(invocation -> {
                Thread.sleep((PrinterManager.getPrinterTimeoutValue() + 1L) * 1000L);
                return null;
            }).when(mockPrinterDevice).printContent(any(), anyInt());
        } catch (Exception e) {
            fail("Unexpected stubbing error: " + e);
        }

        Thread testThread = Thread.currentThread();
        Thread interrupter = new Thread(() -> {
            try {
                Thread.sleep(50);
            } catch (InterruptedException ignored) {
            }
            testThread.interrupt();
        });
        interrupter.start();

        // act/assert
        try {
            printerManager.printReceipt(testContents);
        } catch (PrinterException printerException) {
            assertEquals(DeviceError.UNEXPECTED_ERROR, printerException.getDeviceError());
            verify(mockPrinterLock).unlock();
            // Clear interrupt for subsequent tests.
            Thread.interrupted();
            return;
        } catch (Exception other) {
            Thread.interrupted();
            fail("Expected PrinterException(UNEXPECTED_ERROR), but got: " + other);
        }

        Thread.interrupted();
        fail("Expected Exception, but got none");
    }

    @Test
    public void printReceipt_WhenExecutionExceptionCauseIsUnknown_MapsToFailurePrinterException() {
        // arrange
        List<PrinterContent> testContents = new ArrayList<>();
        when(mockPrinterLock.tryLock()).thenReturn(true);
        try {
            doThrow(new RuntimeException("boom")).when(mockPrinterDevice).printContent(any(), anyInt());
        } catch (PrinterException | JposException e) {
            fail("Unexpected stubbing error: " + e);
        }

        // act/assert
        try {
            printerManager.printReceipt(testContents);
        } catch (PrinterException printerException) {
            assertEquals(DeviceError.UNEXPECTED_ERROR, printerException.getDeviceError());
            verify(mockPrinterLock).unlock();
            return;
        } catch (DeviceException otherDeviceException) {
            fail("Expected PrinterException(UNEXPECTED_ERROR), but got DeviceException: " + otherDeviceException);
        } catch (Exception other) {
            fail("Expected PrinterException(UNEXPECTED_ERROR), but got: " + other);
        }

        fail("Expected exception, but got none");
    }

    @Test
    public void printReceipt_WhenDeviceThrowsJposException() throws DeviceException, JposException {
        //arrange
        List<PrinterContent> testContents = new ArrayList<>();
        when(mockPrinterLock.tryLock()).thenReturn(true);
        doThrow(new JposException(JposConst.JPOS_E_EXTENDED, 24)).when(mockPrinterDevice).printContent(any(), anyInt());

        //act
        try {
            printerManager.printReceipt(testContents);
        }

        //assert
        catch (PrinterException printerException) {
            verify(mockPrinterDevice).printContent(testContents, PrinterStationType.RECEIPT_PRINTER.getValue());
            assertEquals(PrinterError.OUT_OF_PAPER, printerException.getDeviceError());
            verify(mockPrinterLock).unlock();
            return;
        }

        fail("Expected Exception, but got none");
    }

    @Test
    public void printReceipt_WhenDeviceThrowsPrinterException() throws DeviceException, JposException {
        //arrange
        List<PrinterContent> testContents = new ArrayList<>();
        when(mockPrinterLock.tryLock()).thenReturn(true);
        doThrow(new PrinterException(PrinterError.INVALID_FORMAT)).when(mockPrinterDevice).printContent(any(), anyInt());

        //act
        try {
            printerManager.printReceipt(testContents);
        }

        //assert
        catch (PrinterException printerException) {
            verify(mockPrinterDevice).printContent(testContents, PrinterStationType.RECEIPT_PRINTER.getValue());
            assertEquals(PrinterError.INVALID_FORMAT, printerException.getDeviceError());
            verify(mockPrinterLock).unlock();
            return;
        }

        fail("Expected Exception, but got none");
    }

    @Test
    public void frankCheck_WhenLocked_ThrowsException() throws JposException, PrinterException {
        //arrange
        List<PrinterContent> testContents = new ArrayList<>();
        when(mockPrinterLock.tryLock()).thenReturn(false);

        //act
        try {
            printerManager.frankCheck(testContents);
        }

        //assert
        catch(PrinterException printerException) {
            assertEquals(PrinterError.DEVICE_BUSY, printerException.getDeviceError());
            verify(mockPrinterDevice, never()).printContent(any(), anyInt());
            return;
        }

        fail("Expected Exception, but got none");
    }

    @Test
    public void frankCheck_WhenUnlocked_CallsThroughDevice() throws JposException, PrinterException {
        //arrange
        List<PrinterContent> testContents = new ArrayList<>();
        when(mockPrinterLock.tryLock()).thenReturn(true);

        //act
        try {
            printerManager.frankCheck(testContents);
        }

        //assert
        catch(PrinterException printerException) {
            fail("Unlocked should not result in exception");
        }

        verify(mockPrinterDevice).printContent(testContents, PrinterStationType.CHECK_PRINTER.getValue());
        verify(mockPrinterLock).unlock();
    }

    @Test
    public void frankCheck_WhenDeviceThrowsException() throws PrinterException, JposException {
        //arrange
        List<PrinterContent> testContents = new ArrayList<>();
        when(mockPrinterLock.tryLock()).thenReturn(true);
        doThrow(new JposException(JposConst.JPOS_E_EXTENDED)).when(mockPrinterDevice).printContent(any(), anyInt());

        //act
        try {
            printerManager.frankCheck(testContents);
        }

        //assert
        catch (PrinterException printerException) {
            verify(mockPrinterDevice).printContent(testContents, PrinterStationType.CHECK_PRINTER.getValue());
            assertEquals(PrinterError.UNEXPECTED_ERROR, printerException.getDeviceError());
            verify(mockPrinterLock).unlock();
            return;
        }

        fail("Expected Exception, but got none");
    }

    @Test
    public void frankCheck_WhenDeviceThrowsTimeout_ThrowsMicrTimeOut() throws PrinterException, JposException {
        //arrange
        List<PrinterContent> testContents = new ArrayList<>();
        when(mockPrinterLock.tryLock()).thenReturn(true);
        doThrow(new JposException(JposConst.JPOS_E_TIMEOUT)).when(mockPrinterDevice).printContent(any(), anyInt());

        //act
        try {
            printerManager.frankCheck(testContents);
        }

        //assert
        catch (PrinterException printerException) {
            assertEquals(PrinterError.MICR_TIME_OUT, printerException.getDeviceError());
            verify(mockPrinterLock).unlock();
            return;
        }

        fail("Expected Exception, but got none");
    }

    @Test
    public void frankCheck_WhenDeviceThrowsSlipEmpty_ThrowsInsertCheck() throws PrinterException, JposException {
        //arrange
        when(mockPrinterLock.tryLock()).thenReturn(true);
        doThrow(new JposException(JposConst.JPOS_E_EXTENDED, 204)).when(mockPrinterDevice).printContent(any(), anyInt());

        //act
        PrinterException printerException = assertThrows(PrinterException.class, () -> printerManager.frankCheck(new ArrayList<>()));

        //assert
        assertEquals(PrinterError.INSERT_CHECK, printerException.getDeviceError());
        assertEquals("INSERT_CHECK", printerException.getDeviceError().getCode());
        assertEquals("Insert the check and try again.", printerException.getDeviceError().getDescription());
        assertEquals(HttpStatus.BAD_REQUEST, printerException.getDeviceError().getStatusCode());
        verify(mockPrinterLock).unlock();
    }

    @Test
    public void frankCheck_WhenDeviceThrowsSlipForm_ThrowsRemoveCheck() throws JposException, PrinterException {
        when(mockPrinterLock.tryLock()).thenReturn(true);
        doThrow(new JposException(JposConst.JPOS_E_EXTENDED, 205)).when(mockPrinterDevice).printContent(any(), anyInt());

        PrinterException printerException = assertThrows(PrinterException.class, () -> printerManager.frankCheck(new ArrayList<>()));

        assertEquals(PrinterError.REMOVE_CHECK, printerException.getDeviceError());
        assertEquals("REMOVE_CHECK", printerException.getDeviceError().getCode());
        assertEquals("Remove the check and try again.", printerException.getDeviceError().getDescription());
        assertEquals(HttpStatus.BAD_REQUEST, printerException.getDeviceError().getStatusCode());
        verify(mockPrinterLock).unlock();
    }

    @Test
    public void printReceipt_WhenDeviceThrowsPaperJam_ThrowsPaperJam() throws DeviceException, JposException {
        //arrange
        when(mockPrinterLock.tryLock()).thenReturn(true);
        doThrow(new JposException(JposConst.JPOS_E_FAILURE, 10157)).when(mockPrinterDevice).printContent(any(), anyInt());

        //act
        PrinterException printerException = assertThrows(PrinterException.class, () -> printerManager.printReceipt(new ArrayList<>()));

        //assert
        assertEquals(PrinterError.PAPER_JAM, printerException.getDeviceError());
        assertEquals("PAPER_JAM", printerException.getDeviceError().getCode());
        assertEquals("The printer has experienced a jam. Please clear it and try again.", printerException.getDeviceError().getDescription());
        assertEquals(HttpStatus.BAD_REQUEST, printerException.getDeviceError().getStatusCode());
        verify(mockPrinterLock).unlock();
    }

    @Test
    public void printReceipt_WhenDeviceThrowsPrintHeadFailure_ThrowsPrintHeadFailure() throws DeviceException, JposException {
        when(mockPrinterLock.tryLock()).thenReturn(true);
        doThrow(new JposException(JposConst.JPOS_E_FAILURE, 10159)).when(mockPrinterDevice).printContent(any(), anyInt());

        PrinterException printerException = assertThrows(PrinterException.class, () -> printerManager.printReceipt(new ArrayList<>()));

        assertEquals(PrinterError.PRINT_HEAD_FAILURE, printerException.getDeviceError());
        assertEquals("PRINT_HEAD_FAILURE", printerException.getDeviceError().getCode());
        assertEquals("The print head has experienced a failure. Please contact the CSC.", printerException.getDeviceError().getDescription());
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, printerException.getDeviceError().getStatusCode());
        verify(mockPrinterLock).unlock();
    }

    @Test
    public void printReceipt_WhenDeviceThrowsInvalidBarcode_ThrowsInvalidFormat() throws DeviceException, JposException {
        when(mockPrinterLock.tryLock()).thenReturn(true);
        doThrow(new JposException(JposConst.JPOS_E_ILLEGAL, 10181)).when(mockPrinterDevice).printContent(any(), anyInt());

        PrinterException printerException = assertThrows(PrinterException.class, () -> printerManager.printReceipt(new ArrayList<>()));

        assertEquals(PrinterError.INVALID_FORMAT, printerException.getDeviceError());
        verify(mockPrinterLock).unlock();
    }

    @Test
    public void printReceipt_WhenDeviceThrowsGeneric106_ThrowsIllegalOperation() throws DeviceException, JposException {
        //arrange
        when(mockPrinterLock.tryLock()).thenReturn(true);
        doThrow(new JposException(JposConst.JPOS_E_ILLEGAL)).when(mockPrinterDevice).printContent(any(), anyInt());

        //act
        PrinterException printerException = assertThrows(PrinterException.class, () -> printerManager.printReceipt(new ArrayList<>()));

        //assert
        assertEquals(PrinterError.ILLEGAL_OPERATION, printerException.getDeviceError());
        assertEquals(HttpStatus.NOT_FOUND, printerException.getDeviceError().getStatusCode());
    }

    private void assertReceiptJposError(int code, int extendedCode, DeviceError expectedError) throws JposException, PrinterException {
        List<PrinterContent> contents = new ArrayList<>();
        when(mockPrinterLock.tryLock()).thenReturn(true);
        doThrow(new JposException(code, extendedCode)).when(mockPrinterDevice).printContent(any(), anyInt());

        PrinterException exception = assertThrows(PrinterException.class, () -> printerManager.printReceipt(contents));

        assertEquals(expectedError, exception.getDeviceError());
        verify(mockPrinterDevice).printContent(contents, PrinterStationType.RECEIPT_PRINTER.getValue());
        verify(mockPrinterLock).unlock();
    }

    @Test
    public void printReceipt_When106_10170_ThrowsIllegalOperation() throws JposException, PrinterException {
        assertReceiptJposError(106, 10170, PrinterError.ILLEGAL_OPERATION);
    }

    @Test
    public void printReceipt_When106_10180_ThrowsInvalidFormat() throws JposException, PrinterException {
        assertReceiptJposError(106, 10180, PrinterError.INVALID_FORMAT);
    }

    @Test
    public void printReceipt_When106_10182_ThrowsInvalidFormat() throws JposException, PrinterException {
        assertReceiptJposError(106, 10182, PrinterError.INVALID_FORMAT);
    }

    @Test
    public void printReceipt_When114_201_ThrowsCoverOpen() throws JposException, PrinterException {
        assertReceiptJposError(114, 201, PrinterError.COVER_OPEN);
    }

    @Test
    public void printReceipt_When114_203_ThrowsOutOfPaper() throws JposException, PrinterException {
        assertReceiptJposError(114, 203, PrinterError.OUT_OF_PAPER);
    }

    @Test
    public void printReceipt_When114_204_ThrowsInsertCheck() throws JposException, PrinterException {
        assertReceiptJposError(114, 204, PrinterError.INSERT_CHECK);
    }

    @Test
    public void printReceipt_When114_205_ThrowsRemoveCheck() throws JposException, PrinterException {
        assertReceiptJposError(114, 205, PrinterError.REMOVE_CHECK);
    }

    @Test
    public void printReceipt_When114_206_ThrowsInvalidFormat() throws JposException, PrinterException {
        assertReceiptJposError(114, 206, PrinterError.INVALID_FORMAT);
    }

    @Test
    public void printReceipt_When114_207_ThrowsInvalidFormat() throws JposException, PrinterException {
        assertReceiptJposError(114, 207, PrinterError.INVALID_FORMAT);
    }

    @Test
    public void printReceipt_When111_10156_ThrowsPaperJam() throws JposException, PrinterException {
        assertReceiptJposError(111, 10156, PrinterError.PAPER_JAM);
    }

    @Test
    public void printReceipt_When111_10155_ThrowsUnexpectedError() throws JposException, PrinterException {
        assertReceiptJposError(111, 10155, DeviceError.UNEXPECTED_ERROR);
    }

    @Test
    public void printReceipt_When111_10158_ThrowsUnexpectedError() throws JposException, PrinterException {
        assertReceiptJposError(111, 10158, DeviceError.UNEXPECTED_ERROR);
    }

    @Test
    public void printReceipt_When111WithoutExtendedCode_ThrowsUnexpectedError() throws JposException, PrinterException {
        assertReceiptJposError(111, 0, DeviceError.UNEXPECTED_ERROR);
    }

    @Test
    public void printReceipt_When113_1154_ThrowsDeviceBusy() throws JposException, PrinterException {
        assertReceiptJposError(113, 1154, DeviceError.DEVICE_BUSY);
    }

    @Test
    public void printReceipt_When113_10154_ThrowsDeviceBusy() throws JposException, PrinterException {
        assertReceiptJposError(113, 10154, DeviceError.DEVICE_BUSY);
    }

    @Test
    public void printReceipt_When114UnknownExtendedCode_ThrowsUnexpectedError() throws JposException, PrinterException {
        assertReceiptJposError(114, 999, DeviceError.UNEXPECTED_ERROR);
    }

    @Test
    public void printReceipt_When106WithJamExtendedCode_ThrowsIllegalOperation() throws JposException, PrinterException {
        assertReceiptJposError(106, 10157, PrinterError.ILLEGAL_OPERATION);
    }

    @Test
    public void printReceipt_When111WithBarcodeExtendedCode_ThrowsUnexpectedError() throws JposException, PrinterException {
        assertReceiptJposError(111, 10180, DeviceError.UNEXPECTED_ERROR);
    }

    @Test
    public void printReceipt_When113WithJamExtendedCode_ThrowsDeviceBusy() throws JposException, PrinterException {
        assertReceiptJposError(113, 10157, DeviceError.DEVICE_BUSY);
    }

    @Test
    public void printReceipt_WhenDeviceThrowsTimeout_ThrowsPrinterTimeOut() throws DeviceException, JposException {
        //arrange
        List<PrinterContent> testContents = new ArrayList<>();
        when(mockPrinterLock.tryLock()).thenReturn(true);
        doThrow(new JposException(JposConst.JPOS_E_TIMEOUT)).when(mockPrinterDevice).printContent(any(), anyInt());

        //act
        try {
            printerManager.printReceipt(testContents);
        }

        //assert
        catch (PrinterException printerException) {
            assertEquals(PrinterError.PRINTER_TIME_OUT, printerException.getDeviceError());
            verify(mockPrinterLock).unlock();
            return;
        }

        fail("Expected Exception, but got none");
    }

    @Test
    public void getHealth_WhenDeviceOffline_ShouldReturnNotReadyHealthResponse() {
        //arrange
        when(mockPrinterDevice.isConnected()).thenReturn(false);
        when(mockPrinterDevice.getDeviceName()).thenReturn("printer");
        when(mockCacheManager.getCache("printerHealth")).thenReturn(testCache);
        DeviceHealthResponse expected = new DeviceHealthResponse("printer", DeviceHealth.NOTREADY);

        //act
        DeviceHealthResponse deviceHealthResponse = printerManagerCacheFuture.getHealth();

        //assert
        assertEquals("printer", deviceHealthResponse.getDeviceName());
        assertEquals(DeviceHealth.NOTREADY, deviceHealthResponse.getHealthStatus());
        assertEquals(expected.toString(), testCache.get("health").get().toString());
    }

    @Test
    public void getHealth_WhenDeviceOnline_ShouldReturnReadyHealthResponse() {
        //arrange
        when(mockPrinterDevice.isConnected()).thenReturn(true);
        when(mockPrinterDevice.getDeviceName()).thenReturn("printer");
        when(mockCacheManager.getCache("printerHealth")).thenReturn(testCache);
        DeviceHealthResponse expected = new DeviceHealthResponse("printer", DeviceHealth.READY);

        //act
        DeviceHealthResponse deviceHealthResponse = printerManagerCacheFuture.getHealth();

        //assert
        assertEquals("printer", deviceHealthResponse.getDeviceName());
        assertEquals(DeviceHealth.READY, deviceHealthResponse.getHealthStatus());
        assertEquals(expected.toString(), testCache.get("health").get().toString());
    }

    @Test
    public void getHealth_CacheNull_ShouldReturnReadyHealthResponse() {
        //arrange
        when(mockPrinterDevice.isConnected()).thenReturn(true);
        when(mockPrinterDevice.getDeviceName()).thenReturn("printer");
        when(mockCacheManager.getCache("printerHealth")).thenReturn(null);
        DeviceHealthResponse expected = new DeviceHealthResponse("printer", DeviceHealth.READY);

        //act
        DeviceHealthResponse deviceHealthResponse = printerManagerCacheFuture.getHealth();

        //assert
        assertEquals("printer", deviceHealthResponse.getDeviceName());
        assertEquals(DeviceHealth.READY, deviceHealthResponse.getHealthStatus());
    }

    @Test
    public void getStatus_WhenCacheExists() {
        //arrange
        when(mockCacheManager.getCache("printerHealth")).thenReturn(testCache);
        DeviceHealthResponse expected = new DeviceHealthResponse("printer", DeviceHealth.READY);
        testCache.put("health", expected);

        //act
        DeviceHealthResponse deviceHealthResponse = printerManagerCacheFuture.getStatus();

        //assert
        assertEquals(expected.toString(), deviceHealthResponse.toString());
    }

    @Test
    public void getStatus_WhenCacheExists_WhenCheckHealthFlag() {
        //arrange
        when(mockCacheManager.getCache("printerHealth")).thenReturn(testCache);
        DeviceHealthResponse expected = new DeviceHealthResponse("printer", DeviceHealth.READY);
        testCache.put("health", expected);

        printerManagerCacheFuture.connect(); //set check health flag to CHECK_HEALTH
        when(mockPrinterDevice.isConnected()).thenReturn(true); //make sure health returns READY
        when(mockPrinterDevice.getDeviceName()).thenReturn("printer");

        //act
        DeviceHealthResponse deviceHealthResponse = printerManagerCacheFuture.getStatus();

        //assert
        assertEquals(expected.toString(), deviceHealthResponse.toString());
    }

    @Test
    public void getStatus_WhenCacheNull_WhenDeviceOffline() {
        //arrange
        when(mockPrinterDevice.isConnected()).thenReturn(false);
        when(mockPrinterDevice.getDeviceName()).thenReturn("printer");
        when(mockCacheManager.getCache("printerHealth")).thenReturn(testCache);
        DeviceHealthResponse expected = new DeviceHealthResponse("printer", DeviceHealth.NOTREADY);

        //act
        DeviceHealthResponse deviceHealthResponse = printerManagerCacheFuture.getStatus();

        //assert
        assertEquals(expected.toString(), deviceHealthResponse.toString());
    }

    @Test
    public void getStatus_WhenCacheNull_WhenDeviceOnline() {
        //arrange
        when(mockPrinterDevice.isConnected()).thenReturn(true);
        when(mockPrinterDevice.getDeviceName()).thenReturn("printer");
        when(mockCacheManager.getCache("printerHealth")).thenReturn(testCache);
        DeviceHealthResponse expected = new DeviceHealthResponse("printer", DeviceHealth.READY);

        //act
        DeviceHealthResponse deviceHealthResponse = printerManagerCacheFuture.getStatus();

        //assert
        assertEquals(expected.toString(), deviceHealthResponse.toString());
    }

    @Test
    public void getStatus_WhenCacheNull_CallHealth() {
        //arrange
        when(mockPrinterDevice.isConnected()).thenReturn(true);
        when(mockPrinterDevice.getDeviceName()).thenReturn("printer");
        when(mockCacheManager.getCache("printerHealth")).thenReturn(null);
        DeviceHealthResponse expected = new DeviceHealthResponse("printer", DeviceHealth.READY);

        //act
        DeviceHealthResponse deviceHealthResponse = printerManagerCacheFuture.getStatus();

        //assert
        assertEquals(expected.toString(), deviceHealthResponse.toString());
    }
}
