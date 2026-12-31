package snunit.tests

import java.util.concurrent.atomic.AtomicInteger
import scala.scalanative.unsafe.*
import snunit.*
import snunit.unsafe.{*, given}

/** Like [[GcBackgroundThread]], but the main thread waits in `nxt_unit_run` of libunit, as an application with its own
  * loop over the bindings of `snunit.unsafe` does, instead of in `SyncServer.listen()`. If the GC considers the thread
  * running while `nxt_unit_run` waits for unit, it aborts after `SCALANATIVE_GC_SYNC_TIMEOUT_MS`.
  */
object GcUnitRun {
  private val requests = new AtomicInteger

  def main(args: Array[String]): Unit = {
    val background = new Thread(() => {
      while (true) {
        val garbage = Array.fill(1 << 18)(new Object)
        System.gc()
        if (garbage.isEmpty) println()
        Thread.sleep(100)
      }
    })
    background.setDaemon(true)
    background.start()

    ServerBuilder.setRequestHandler(req => {
      // Allocates and collects in the handler, a callback of unit called from inside `nxt_unit_run`
      val garbage = Array.fill(1 << 16)(new Object)
      System.gc()
      if (garbage.isEmpty) println()
      req.send(
        statusCode = StatusCode.OK,
        content = s"${requests.incrementAndGet()}\n",
        headers = Headers("Content-Type" -> "text/plain")
      )
    })
    val initArray = new Array[Byte](sizeof[nxt_unit_init_t].toInt)
    val init = initArray.at(0).asInstanceOf[nxt_unit_init_t_*]
    ServerBuilder.setBaseHandlers(init)
    val ctx = nxt_unit_init(init)
    if (ctx.isNull) throw new Exception("Failed to create Unit object")
    nxt_unit_run(ctx)
    nxt_unit_done(ctx)
  }
}
