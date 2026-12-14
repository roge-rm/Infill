package com.rm.infill.sim

/** Staffing by zone for [BalanceCompare]: reached and staffed percent, weighted by jobs. */
object BalanceExtra {
    const val HEADER = ",reachC,staffC,lowC,reachI,staffI,lowI,reachO,staffO,lowO,sent,placed,unemployment,otherJobs,vacant,idle,commutersOut,commutersIn,jobs0,jobs1,jobs2,jobs3,workers0,workers1,workers2,workers3"

    fun columns(c: City): String {
        val out = StringBuilder()
        for (z in listOf(Zone.COMMERCIAL, Zone.INDUSTRIAL, Zone.OFFICE)) {
            var jobs = 0L
            var reach = 0L
            var staff = 0L
            var low = 0L
            for (b in c.allBuildings) {
                if (b.type.zone != z || b.underway > 0) continue
                val n = b.type.capacity.toLong()
                jobs += n
                reach += n * c.reached(b)
                staff += n * c.staffShareOf(b).coerceIn(0, 100)
                if (c.staffShareOf(b) < Balance.STAFF_LOW) low += n
            }
            val d = jobs.coerceAtLeast(1)
            out.append(",${reach / d},${staff / d},${low * 100 / d}")
        }
        val t = City::class.java.getDeclaredField("traffic").apply { isAccessible = true }.get(c) as Traffic
        out.append(",${t.workersSent},${t.workersPlaced},${c.stats.unemployment}")
        val s = c.stats
        out.append(",${s.otherJobs},${s.vacant},${s.idle},${s.commutersOut},${s.commutersIn}")
        for (k in 0 until 4) out.append(",${s.jobsBy.getOrElse(k) { 0 }}")
        for (k in 0 until 4) out.append(",${s.workersBy.getOrElse(k) { 0 }}")
        return out.toString()
    }
}
