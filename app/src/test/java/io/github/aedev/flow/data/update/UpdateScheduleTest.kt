package io.github.aedev.flow.data.update

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class UpdateScheduleTest {
    @Test
    fun `a skipped or already shown version is not announced again`() {
        assertThat(UpdateSchedule.mayAnnounce("2.3.0", skippedVersion = "2.3.0", announcedVersion = null)).isFalse()
        assertThat(UpdateSchedule.mayAnnounce("2.3.0", skippedVersion = null, announcedVersion = "2.3.0")).isFalse()
        assertThat(UpdateSchedule.mayAnnounce("2.3.1", skippedVersion = "2.3.0", announcedVersion = "2.3.0")).isTrue()
    }
}
