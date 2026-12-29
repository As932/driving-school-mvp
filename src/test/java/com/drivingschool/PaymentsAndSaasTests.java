package com.drivingschool;

import com.drivingschool.model.Payment;
import com.drivingschool.model.SchoolSubscription;
import com.drivingschool.service.SaaSRevenueService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:test_payments_saas;DB_CLOSE_DELAY=-1"
})
class PaymentsAndSaasTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SaaSRevenueService saasRevenueService;

    @Test
    @WithMockUser(username = "stanciu.andreea", roles = "TRAINEE")
    void traineeOnlinePaymentUpdatesHistoryAndCommission() throws Exception {
        BigDecimal beforeCommission = saasRevenueService.getPlatformRevenueSummary().getIntermediationCommissionEarned();

        mockMvc.perform(get("/trainee/payments")).andExpect(status().isOk());

        mockMvc.perform(post("/trainee/payments/pay")
                        .with(csrf())
                        .param("amount", "500.00")
                        .param("cardHolder", "Andreea Stanciu")
                        .param("cardLast4", "9876"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/trainee/payments"));

        BigDecimal afterCommission = saasRevenueService.getPlatformRevenueSummary().getIntermediationCommissionEarned();
        assertTrue(afterCommission.compareTo(beforeCommission) > 0, "Commission should increase after online payment");
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void adminSaasPlanSwitchUpdatesMonthlyFeeAndCommissionRate() throws Exception {
        mockMvc.perform(get("/admin/dashboard"))
                .andExpect(status().isOk())
                .andExpect(model().attributeExists("revenueSummary"));

        mockMvc.perform(post("/admin/saas/plan")
                        .with(csrf())
                        .param("planTier", "ENTERPRISE"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/dashboard"));

        SchoolSubscription sub = saasRevenueService.getOrCreateSchoolSubscription();
        assertEquals("ENTERPRISE", sub.getPlanTier());
        assertEquals(0, new BigDecimal("899.00").compareTo(sub.getMonthlyFee()));
        assertEquals(0, new BigDecimal("3.00").compareTo(sub.getCommissionRatePct()));
    }

    @Test
    void onlinePaymentRejectsInvalidAmounts() {
        assertThrows(IllegalArgumentException.class, () ->
                saasRevenueService.processOnlineTraineePayment(1, new BigDecimal("5.00"), "Test", "4242"));
        Payment ok = saasRevenueService.processOnlineTraineePayment(1, new BigDecimal("250.00"), "Andreea", "1111");
        assertNotNull(ok.getPaymentId());
        assertTrue(ok.getDetails().contains("1111"));
    }
}
